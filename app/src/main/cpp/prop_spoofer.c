#define _GNU_SOURCE
#include <android/dlext.h>
#include <android/log.h>
#include <dlfcn.h>
#include <elf.h>
#include <fcntl.h>
#include <jni.h>
#include <link.h>
#include <stdatomic.h>
#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <sys/mman.h>
#include <sys/syscall.h>
#include <sys/system_properties.h>
#include <unistd.h>

#define MAX_OVERRIDES 48
#define PROP_VAL_CAP 92
#define PROP_NAME_CAP 128

#ifndef MFD_CLOEXEC
#define MFD_CLOEXEC 0x0001U
#endif

#if defined(__LP64__)
#define ELF_R_SYM(i) ELF64_R_SYM(i)
#define ELF_R_TYPE(i) ELF64_R_TYPE(i)
#else
#define ELF_R_SYM(i) ELF32_R_SYM(i)
#define ELF_R_TYPE(i) ELF32_R_TYPE(i)
#endif

/**
 * Mirrors Bionic's internal `prop_info` layout so unhooked system functions can still
 * safely read a pointer returned by `__system_property_find` for synthetic properties.
 */
typedef struct {
    _Atomic uint32_t serial;
    char value[PROP_VAL_CAP];
    char name[PROP_NAME_CAP];
} CompatPropInfo;

_Static_assert(offsetof(CompatPropInfo, serial) == 0, "prop_info.serial offset mismatch");
_Static_assert(offsetof(CompatPropInfo, value) == 4, "prop_info.value offset mismatch");
_Static_assert(offsetof(CompatPropInfo, name) == 96, "prop_info.name offset mismatch");

static CompatPropInfo g_props[MAX_OVERRIDES];
static _Atomic int g_prop_count = 0;

static char g_app_data_dir[256];
static size_t g_app_data_dir_len = 0;

static _Atomic bool g_installed = false;
static _Atomic bool g_hidden = false;
static _Thread_local int tls_in_refresh = 0;

typedef int (*fn_prop_get)(const char *, char *);
typedef const prop_info *(*fn_prop_find)(const char *);
typedef void (*fn_prop_read)(const prop_info *, char *, char *);
typedef void (*fn_prop_cb)(void *, const char *, const char *, uint32_t);
typedef void (*fn_prop_read_callback)(const prop_info *, fn_prop_cb, void *);
typedef void *(*fn_dlopen)(const char *, int);
typedef void *(*fn_android_dlopen_ext)(const char *, int, const android_dlextinfo *);

static fn_prop_get orig_prop_get = NULL;
static fn_prop_find orig_prop_find = NULL;
static fn_prop_read orig_prop_read = NULL;
static fn_prop_read_callback orig_prop_read_cb = NULL;
static fn_dlopen orig_dlopen = NULL;
static fn_android_dlopen_ext orig_android_dlopen_ext = NULL;

static int refresh_plt_hooks(void);

static void bounded_copy(char *dst, size_t cap, const char *src) {
    if (!dst || cap == 0) return;
    if (!src) {
        dst[0] = '\0';
        return;
    }
    size_t i = 0;
    while (i + 1 < cap && src[i] != '\0') {
        dst[i] = src[i];
        i++;
    }
    dst[i] = '\0';
}

static const CompatPropInfo *find_override(const char *name) {
    if (!name) return NULL;
    int count = atomic_load_explicit(&g_prop_count, memory_order_acquire);
    if (count <= 0) return NULL;
    if (count > MAX_OVERRIDES) count = MAX_OVERRIDES;
    for (int i = 0; i < count; i++) {
        if (strcmp(g_props[i].name, name) == 0) {
            return &g_props[i];
        }
    }
    return NULL;
}

static bool is_our_prop(const prop_info *pi) {
    uintptr_t addr = (uintptr_t)pi;
    uintptr_t begin = (uintptr_t)&g_props[0];
    uintptr_t end = (uintptr_t)&g_props[MAX_OVERRIDES];
    return addr >= begin && addr < end;
}

static int my_system_property_get(const char *name, char *value) {
    const CompatPropInfo *ov = find_override(name);
    if (ov) {
        if (value) {
            bounded_copy(value, PROP_VAL_CAP, ov->value);
        }
        return (int)strlen(ov->value);
    }
    return orig_prop_get ? orig_prop_get(name, value) : 0;
}

static const prop_info *my_system_property_find(const char *name) {
    const CompatPropInfo *ov = find_override(name);
    if (ov) {
        return (const prop_info *)ov;
    }
    return orig_prop_find ? orig_prop_find(name) : NULL;
}

static void my_system_property_read(const prop_info *pi, char *name, char *value) {
    if (!pi) return;
    if (is_our_prop(pi)) {
        const CompatPropInfo *ov = (const CompatPropInfo *)pi;
        if (name) {
            bounded_copy(name, PROP_NAME_CAP, ov->name);
        }
        if (value) {
            bounded_copy(value, PROP_VAL_CAP, ov->value);
        }
        return;
    }
    char local_name[256];
    local_name[0] = '\0';
    char *target_name = name ? name : local_name;
    if (orig_prop_read) {
        orig_prop_read(pi, target_name, value);
    }
    if (value && target_name[0] != '\0') {
        const CompatPropInfo *ov = find_override(target_name);
        if (ov) {
            bounded_copy(value, PROP_VAL_CAP, ov->value);
        }
    }
}

typedef struct {
    fn_prop_cb orig_cb;
    void *orig_cookie;
} CallbackWrap;

static void wrapped_prop_cb(void *cookie, const char *name, const char *value, uint32_t serial) {
    const CallbackWrap *wrap = (const CallbackWrap *)cookie;
    if (!wrap || !wrap->orig_cb) return;
    const CompatPropInfo *ov = find_override(name);
    if (ov) {
        wrap->orig_cb(wrap->orig_cookie, name, ov->value, serial);
    } else {
        wrap->orig_cb(wrap->orig_cookie, name, value, serial);
    }
}

static void my_system_property_read_callback(const prop_info *pi, fn_prop_cb cb, void *cookie) {
    if (!pi || !cb) return;
    if (is_our_prop(pi)) {
        const CompatPropInfo *ov = (const CompatPropInfo *)pi;
        cb(cookie, ov->name, ov->value, 0);
        return;
    }
    if (orig_prop_read_cb) {
        CallbackWrap wrap = {.orig_cb = cb, .orig_cookie = cookie};
        orig_prop_read_cb(pi, wrapped_prop_cb, &wrap);
    }
}

static void *my_dlopen(const char *filename, int flags) {
    void *handle = orig_dlopen ? orig_dlopen(filename, flags) : NULL;
    if (handle && tls_in_refresh == 0) {
        tls_in_refresh = 1;
        refresh_plt_hooks();
        tls_in_refresh = 0;
    }
    return handle;
}

static void *my_android_dlopen_ext(const char *filename, int flags, const android_dlextinfo *extinfo) {
    void *handle = orig_android_dlopen_ext ? orig_android_dlopen_ext(filename, flags, extinfo) : NULL;
    if (handle && tls_in_refresh == 0) {
        tls_in_refresh = 1;
        refresh_plt_hooks();
        tls_in_refresh = 0;
    }
    return handle;
}

static bool starts_with(const char *str, const char *prefix) {
    size_t plen = strlen(prefix);
    return strncmp(str, prefix, plen) == 0;
}

static bool should_patch_library(const char *path) {
    if (!path || path[0] == '\0') return false;
    if (strstr(path, "libimpad_native.so") != NULL) return false;
    if (strstr(path, "libimpad_zygisk.so") != NULL) return false;
    if (strstr(path, ".oat_rt_") != NULL) return false;
    if (strstr(path, "/memfd:") != NULL) return false;
    if (strstr(path, "lsposed") != NULL) return false;
    if (strstr(path, "lspd") != NULL) return false;
    if (strstr(path, "zygisk") != NULL) return false;
    if (strstr(path, "shamiko") != NULL) return false;

    if (starts_with(path, "/apex/") ||
        starts_with(path, "/system/") ||
        starts_with(path, "/vendor/") ||
        starts_with(path, "/product/") ||
        starts_with(path, "/system_ext/") ||
        starts_with(path, "/data/adb/") ||
        starts_with(path, "/data/misc/")) {
        return false;
    }

    if (starts_with(path, "/data/app/") ||
        starts_with(path, "/data/data/") ||
        starts_with(path, "/data/user/") ||
        starts_with(path, "/data/user_de/") ||
        starts_with(path, "/mnt/expand/")) {
        return true;
    }

    if (g_app_data_dir_len > 0 && strncmp(path, g_app_data_dir, g_app_data_dir_len) == 0) {
        return true;
    }

    return false;
}

static void *lookup_replacement(const char *sym_name) {
    if (!sym_name) return NULL;
    if (strcmp(sym_name, "__system_property_get") == 0 && orig_prop_get) {
        return (void *)my_system_property_get;
    }
    if (strcmp(sym_name, "__system_property_find") == 0 && orig_prop_find) {
        return (void *)my_system_property_find;
    }
    if (strcmp(sym_name, "__system_property_read") == 0 && orig_prop_read) {
        return (void *)my_system_property_read;
    }
    if (strcmp(sym_name, "__system_property_read_callback") == 0 && orig_prop_read_cb) {
        return (void *)my_system_property_read_callback;
    }
    if (strcmp(sym_name, "dlopen") == 0 && orig_dlopen) {
        return (void *)my_dlopen;
    }
    if (strcmp(sym_name, "android_dlopen_ext") == 0 && orig_android_dlopen_ext) {
        return (void *)my_android_dlopen_ext;
    }
    return NULL;
}

static bool is_patchable_reloc_type(unsigned long r_type) {
#if defined(__aarch64__)
    return r_type == R_AARCH64_JUMP_SLOT ||
           r_type == R_AARCH64_GLOB_DAT ||
           r_type == R_AARCH64_ABS64;
#elif defined(__arm__)
    return r_type == R_ARM_JUMP_SLOT ||
           r_type == R_ARM_GLOB_DAT ||
           r_type == R_ARM_ABS32;
#else
    (void)r_type;
    return false;
#endif
}

static int write_got_slot(void **slot, void *replacement, uintptr_t relro_start, uintptr_t relro_end) {
    if (__atomic_load_n(slot, __ATOMIC_ACQUIRE) == replacement) {
        return 0;
    }
    long ps = sysconf(_SC_PAGESIZE);
    size_t page_size = (ps > 0) ? (size_t)ps : 4096U;
    uintptr_t slot_addr = (uintptr_t)slot;
    uintptr_t page_start = slot_addr & ~(uintptr_t)(page_size - 1U);

    if (mprotect((void *)page_start, page_size, PROT_READ | PROT_WRITE) != 0) {
        return 0;
    }
    __atomic_store_n(slot, replacement, __ATOMIC_RELEASE);

    if (relro_end > relro_start && slot_addr >= relro_start && slot_addr < relro_end) {
        uintptr_t page_end = page_start + page_size;
        if (relro_start <= page_start && relro_end >= page_end) {
            mprotect((void *)page_start, page_size, PROT_READ);
        }
    }
    return 1;
}

static uintptr_t resolve_dyn_ptr(uintptr_t val, ElfW(Addr) bias, ElfW(Addr) max_vaddr) {
    if (val == 0) return 0;
    return (val < (uintptr_t)max_vaddr) ? ((uintptr_t)bias + val) : val;
}

static int patch_rela_table(
    const ElfW(Rela) *table,
    size_t byte_size,
    ElfW(Addr) bias,
    const ElfW(Sym) *symtab,
    const char *strtab,
    size_t strsz,
    uintptr_t relro_start,
    uintptr_t relro_end
) {
    if (!table || byte_size < sizeof(ElfW(Rela))) return 0;
    int patched = 0;
    size_t count = byte_size / sizeof(ElfW(Rela));
    for (size_t i = 0; i < count; i++) {
        unsigned long r_sym = (unsigned long)ELF_R_SYM(table[i].r_info);
        unsigned long r_type = (unsigned long)ELF_R_TYPE(table[i].r_info);
        if (r_sym == 0 || !is_patchable_reloc_type(r_type)) continue;
        uint32_t st_name = symtab[r_sym].st_name;
        if (strsz > 0 && st_name >= strsz) continue;
        const char *sym_name = strtab + st_name;
        void *replacement = lookup_replacement(sym_name);
        if (!replacement) continue;
        void **slot = (void **)((uintptr_t)bias + (uintptr_t)table[i].r_offset);
        patched += write_got_slot(slot, replacement, relro_start, relro_end);
    }
    return patched;
}

static int patch_rel_table(
    const ElfW(Rel) *table,
    size_t byte_size,
    ElfW(Addr) bias,
    const ElfW(Sym) *symtab,
    const char *strtab,
    size_t strsz,
    uintptr_t relro_start,
    uintptr_t relro_end
) {
    if (!table || byte_size < sizeof(ElfW(Rel))) return 0;
    int patched = 0;
    size_t count = byte_size / sizeof(ElfW(Rel));
    for (size_t i = 0; i < count; i++) {
        unsigned long r_sym = (unsigned long)ELF_R_SYM(table[i].r_info);
        unsigned long r_type = (unsigned long)ELF_R_TYPE(table[i].r_info);
        if (r_sym == 0 || !is_patchable_reloc_type(r_type)) continue;
        uint32_t st_name = symtab[r_sym].st_name;
        if (strsz > 0 && st_name >= strsz) continue;
        const char *sym_name = strtab + st_name;
        void *replacement = lookup_replacement(sym_name);
        if (!replacement) continue;
        void **slot = (void **)((uintptr_t)bias + (uintptr_t)table[i].r_offset);
        patched += write_got_slot(slot, replacement, relro_start, relro_end);
    }
    return patched;
}

static int phdr_callback(struct dl_phdr_info *info, size_t size, void *data) {
    (void)size;
    int *total_patched = (int *)data;
    if (!info || !should_patch_library(info->dlpi_name)) {
        return 0;
    }

    const ElfW(Dyn) *dyn = NULL;
    ElfW(Addr) max_vaddr = 0;
    uintptr_t relro_start = 0;
    uintptr_t relro_end = 0;

    for (ElfW(Half) i = 0; i < info->dlpi_phnum; i++) {
        const ElfW(Phdr) *ph = &info->dlpi_phdr[i];
        if (ph->p_type == PT_LOAD) {
            ElfW(Addr) seg_end = ph->p_vaddr + ph->p_memsz;
            if (seg_end > max_vaddr) max_vaddr = seg_end;
        } else if (ph->p_type == PT_DYNAMIC) {
            dyn = (const ElfW(Dyn) *)((uintptr_t)info->dlpi_addr + (uintptr_t)ph->p_vaddr);
        } else if (ph->p_type == PT_GNU_RELRO) {
            relro_start = (uintptr_t)info->dlpi_addr + (uintptr_t)ph->p_vaddr;
            relro_end = relro_start + (uintptr_t)ph->p_memsz;
        }
    }

    if (!dyn || max_vaddr == 0) return 0;

    uintptr_t symtab_ptr = 0;
    uintptr_t strtab_ptr = 0;
    size_t strsz = 0;
    uintptr_t jmprel_ptr = 0;
    size_t pltrelsz = 0;
    uintptr_t pltrel_type = 0;
    uintptr_t rela_ptr = 0;
    size_t relasz = 0;
    uintptr_t rel_ptr = 0;
    size_t relsz = 0;
    size_t syment = sizeof(ElfW(Sym));

    for (; dyn->d_tag != DT_NULL; dyn++) {
        switch (dyn->d_tag) {
            case DT_SYMTAB: symtab_ptr = dyn->d_un.d_ptr; break;
            case DT_STRTAB: strtab_ptr = dyn->d_un.d_ptr; break;
            case DT_STRSZ:  strsz = (size_t)dyn->d_un.d_val; break;
            case DT_SYMENT: syment = (size_t)dyn->d_un.d_val; break;
            case DT_JMPREL: jmprel_ptr = dyn->d_un.d_ptr; break;
            case DT_PLTRELSZ: pltrelsz = (size_t)dyn->d_un.d_val; break;
            case DT_PLTREL: pltrel_type = (uintptr_t)dyn->d_un.d_val; break;
            case DT_RELA:   rela_ptr = dyn->d_un.d_ptr; break;
            case DT_RELASZ: relasz = (size_t)dyn->d_un.d_val; break;
            case DT_REL:    rel_ptr = dyn->d_un.d_ptr; break;
            case DT_RELSZ:  relsz = (size_t)dyn->d_un.d_val; break;
            default: break;
        }
    }

    if (!symtab_ptr || !strtab_ptr || syment != sizeof(ElfW(Sym))) return 0;

    const ElfW(Sym) *symtab = (const ElfW(Sym) *)resolve_dyn_ptr(symtab_ptr, info->dlpi_addr, max_vaddr);
    const char *strtab = (const char *)resolve_dyn_ptr(strtab_ptr, info->dlpi_addr, max_vaddr);
    if (!symtab || !strtab) return 0;

    int count = 0;
    if (jmprel_ptr && pltrelsz > 0) {
        uintptr_t jptr = resolve_dyn_ptr(jmprel_ptr, info->dlpi_addr, max_vaddr);
        if (pltrel_type == DT_RELA) {
            count += patch_rela_table((const ElfW(Rela) *)jptr, pltrelsz, info->dlpi_addr, symtab, strtab, strsz, relro_start, relro_end);
        } else if (pltrel_type == DT_REL) {
            count += patch_rel_table((const ElfW(Rel) *)jptr, pltrelsz, info->dlpi_addr, symtab, strtab, strsz, relro_start, relro_end);
        }
    }
    if (rela_ptr && relasz > 0) {
        uintptr_t rptr = resolve_dyn_ptr(rela_ptr, info->dlpi_addr, max_vaddr);
        count += patch_rela_table((const ElfW(Rela) *)rptr, relasz, info->dlpi_addr, symtab, strtab, strsz, relro_start, relro_end);
    }
    if (rel_ptr && relsz > 0) {
        uintptr_t rptr = resolve_dyn_ptr(rel_ptr, info->dlpi_addr, max_vaddr);
        count += patch_rel_table((const ElfW(Rel) *)rptr, relsz, info->dlpi_addr, symtab, strtab, strsz, relro_start, relro_end);
    }

    if (total_patched) {
        *total_patched += count;
    }
    return 0;
}

static int refresh_plt_hooks(void) {
    int total = 0;
    dl_iterate_phdr(phdr_callback, &total);
    return total;
}

typedef struct {
    uintptr_t start;
    uintptr_t end;
    int prot;
} MapSeg;

static bool parse_maps_line(const char *line, MapSeg *seg) {
    if (strstr(line, "libimpad_native.so") == NULL && strstr(line, ".oat_rt_prop.so") == NULL) {
        return false;
    }
    unsigned long s = 0, e = 0;
    char perms[8] = {0};
    if (sscanf(line, "%lx-%lx %7s", &s, &e, perms) != 3) return false;
    if (e <= s) return false;
    int prot = 0;
    if (strchr(perms, 'r')) prot |= PROT_READ;
    if (strchr(perms, 'w')) prot |= PROT_WRITE;
    if (strchr(perms, 'x')) prot |= PROT_EXEC;
    seg->start = (uintptr_t)s;
    seg->end = (uintptr_t)e;
    seg->prot = prot;
    return true;
}

static void hide_self_maps(void) {
    if (atomic_exchange_explicit(&g_hidden, true, memory_order_acq_rel)) return;

    int fd = (int)syscall(__NR_openat, AT_FDCWD, "/proc/self/maps", O_RDONLY | O_CLOEXEC, 0);
    if (fd < 0) return;

    MapSeg segs[32];
    size_t seg_count = 0;
    char line[1024];
    size_t line_len = 0;
    char buf[4096];
    ssize_t n;

    while ((n = read(fd, buf, sizeof(buf))) > 0) {
        for (ssize_t i = 0; i < n; i++) {
            char ch = buf[i];
            if (ch == '\n') {
                line[line_len] = '\0';
                if (seg_count < 32 && parse_maps_line(line, &segs[seg_count])) {
                    seg_count++;
                }
                line_len = 0;
            } else if (line_len + 1 < sizeof(line)) {
                line[line_len++] = ch;
            }
        }
    }
    if (line_len > 0 && seg_count < 32) {
        line[line_len] = '\0';
        if (parse_maps_line(line, &segs[seg_count])) {
            seg_count++;
        }
    }
    close(fd);

    for (size_t i = 0; i < seg_count; i++) {
        size_t len = segs[i].end - segs[i].start;
        int prot = segs[i].prot;
        if (prot == PROT_NONE) continue;

        bool added_read = (prot & PROT_READ) == 0;
        if (added_read && mprotect((void *)segs[i].start, len, prot | PROT_READ) != 0) {
            continue;
        }

        int mfd = (int)syscall(__NR_memfd_create, "jit-cache", (unsigned long)MFD_CLOEXEC);
        if (mfd < 0) {
            if (added_read) mprotect((void *)segs[i].start, len, prot);
            continue;
        }
        if (ftruncate(mfd, (off_t)len) != 0) {
            close(mfd);
            if (added_read) mprotect((void *)segs[i].start, len, prot);
            continue;
        }

        size_t written = 0;
        bool write_ok = true;
        while (written < len) {
            ssize_t w = write(mfd, (const void *)(segs[i].start + written), len - written);
            if (w <= 0) {
                write_ok = false;
                break;
            }
            written += (size_t)w;
        }
        if (added_read) {
            mprotect((void *)segs[i].start, len, prot);
        }
        if (write_ok) {
            if (prot & PROT_EXEC) {
                void *mapped = mmap((void *)segs[i].start, len, prot, MAP_PRIVATE | MAP_FIXED, mfd, 0);
                if (mapped != MAP_FAILED) {
                    __builtin___clear_cache((char *)segs[i].start, (char *)segs[i].end);
                }
            } else {
                void *mapped = mmap((void *)segs[i].start, len, PROT_READ | PROT_WRITE, MAP_PRIVATE | MAP_FIXED, mfd, 0);
                if (mapped != MAP_FAILED && prot != (PROT_READ | PROT_WRITE)) {
                    mprotect(mapped, len, prot);
                }
            }
        }
        close(mfd);
    }
}

static void resolve_originals(void) {
    if (orig_prop_get) return;
    void *libc_handle = dlopen("libc.so", RTLD_NOW | RTLD_NOLOAD);
    if (!libc_handle) libc_handle = RTLD_DEFAULT;
    orig_prop_get = (fn_prop_get)dlsym(libc_handle, "__system_property_get");
    orig_prop_find = (fn_prop_find)dlsym(libc_handle, "__system_property_find");
    orig_prop_read = (fn_prop_read)dlsym(libc_handle, "__system_property_read");
    orig_prop_read_cb = (fn_prop_read_callback)dlsym(libc_handle, "__system_property_read_callback");

    void *libdl_handle = dlopen("libdl.so", RTLD_NOW | RTLD_NOLOAD);
    if (!libdl_handle) libdl_handle = RTLD_DEFAULT;
    orig_dlopen = (fn_dlopen)dlsym(libdl_handle, "dlopen");
    orig_android_dlopen_ext = (fn_android_dlopen_ext)dlsym(libdl_handle, "android_dlopen_ext");
}

static jint jni_native_install(
    JNIEnv *env,
    jclass clazz,
    jobjectArray keys,
    jobjectArray values,
    jstring data_dir
) {
    (void)clazz;
    if (!keys || !values) return 0;

    jsize klen = (*env)->GetArrayLength(env, keys);
    jsize vlen = (*env)->GetArrayLength(env, values);
    jsize count = (klen < vlen) ? klen : vlen;
    if (count <= 0) return 0;
    if (count > MAX_OVERRIDES) count = MAX_OVERRIDES;

    if (data_dir) {
        const char *dd = (*env)->GetStringUTFChars(env, data_dir, NULL);
        if (dd) {
            bounded_copy(g_app_data_dir, sizeof(g_app_data_dir), dd);
            g_app_data_dir_len = strlen(g_app_data_dir);
            (*env)->ReleaseStringUTFChars(env, data_dir, dd);
        }
    }

    int stored = 0;
    for (jsize i = 0; i < count; i++) {
        jstring jk = (jstring)(*env)->GetObjectArrayElement(env, keys, i);
        jstring jv = (jstring)(*env)->GetObjectArrayElement(env, values, i);
        if (jk && jv) {
            const char *k = (*env)->GetStringUTFChars(env, jk, NULL);
            const char *v = (*env)->GetStringUTFChars(env, jv, NULL);
            if (k && v && strlen(k) < PROP_NAME_CAP && strlen(v) < PROP_VAL_CAP) {
                atomic_store_explicit(&g_props[stored].serial, 0, memory_order_relaxed);
                bounded_copy(g_props[stored].name, PROP_NAME_CAP, k);
                bounded_copy(g_props[stored].value, PROP_VAL_CAP, v);
                stored++;
            }
            if (k) (*env)->ReleaseStringUTFChars(env, jk, k);
            if (v) (*env)->ReleaseStringUTFChars(env, jv, v);
        }
        if (jk) (*env)->DeleteLocalRef(env, jk);
        if (jv) (*env)->DeleteLocalRef(env, jv);
    }

    atomic_store_explicit(&g_prop_count, stored, memory_order_release);
    resolve_originals();
    atomic_store_explicit(&g_installed, true, memory_order_release);

    int patched = refresh_plt_hooks();
    hide_self_maps();
    return (jint)patched;
}

static jint jni_native_refresh(JNIEnv *env, jclass clazz) {
    (void)env;
    (void)clazz;
    if (!atomic_load_explicit(&g_installed, memory_order_acquire)) {
        return 0;
    }
    return (jint)refresh_plt_hooks();
}

__attribute__((visibility("default")))
JNIEXPORT jint JNI_OnLoad(JavaVM *vm, void *reserved) {
    (void)reserved;
    JNIEnv *env = NULL;
    if ((*vm)->GetEnv(vm, (void **)&env, JNI_VERSION_1_6) != JNI_OK || !env) {
        return JNI_ERR;
    }
    jclass cls = (*env)->FindClass(env, "io/github/ezta23x/impadultra/core/NativePropSpoofer");
    if (!cls) {
        (*env)->ExceptionClear(env);
        return JNI_VERSION_1_6;
    }
    static const JNINativeMethod methods[] = {
        {"nativeInstall", "([Ljava/lang/String;[Ljava/lang/String;Ljava/lang/String;)I", (void *)jni_native_install},
        {"nativeRefresh", "()I", (void *)jni_native_refresh},
    };
    if ((*env)->RegisterNatives(env, cls, methods, (jint)(sizeof(methods) / sizeof(methods[0]))) != 0) {
        (*env)->ExceptionClear(env);
        (*env)->DeleteLocalRef(env, cls);
        return JNI_ERR;
    }
    (*env)->DeleteLocalRef(env, cls);
    return JNI_VERSION_1_6;
}
