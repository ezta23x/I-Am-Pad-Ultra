// lifecycle — Zygisk module lifecycle callbacks
//
// Implements the three specialization hooks called by the Zygisk framework:
// `preAppSpecialize` (allow-list + scope.conf + QQ zero-hook COW / non-QQ FD capture),
// `postAppSpecialize` (in-memory DEX & FD-based DexKit load, RegisterNatives, ZygiskEntry), and
// `preServerSpecialize` (dlclose — module does not inject into system_server).

use crate::payload::AlignedDexBuffer;
use crate::zygisk::{ApiTable, AppSpecializeArgs, DLCLOSE_MODULE_LIBRARY, ServerSpecializeArgs};
use crate::{loge, logi, logw};
use jni::sys::{JNI_FALSE, JNI_TRUE, JNIEnv as RawJNIEnv, jobject, jstring};
use std::{
    ffi::{CStr, c_char},
    os::{
        fd::{FromRawFd, OwnedFd},
        unix::io::{AsRawFd, RawFd},
    },
};

pub struct ImpPadModule {
    pub api: *mut ApiTable,
    pub env: *mut RawJNIEnv,
    // filled in preAppSpecialize
    pub module_dir_fd: Option<OwnedFd>,
    pub data_dir: String,
    pub process_name: String,
    pub dex_names: Vec<String>,
    pub enabled: bool,
    // kept alive in postAppSpecialize for the lifetime of InMemoryDexClassLoader
    pub dex_buffers: Vec<AlignedDexBuffer>,
    pub module_classloader: Option<jobject>,
}

impl ImpPadModule {
    pub fn new(api: *mut ApiTable, env: *mut RawJNIEnv) -> Self {
        Self {
            api,
            env,
            module_dir_fd: None,
            data_dir: String::new(),
            process_name: String::new(),
            dex_names: Vec::new(),
            enabled: false,
            dex_buffers: Vec::new(),
            module_classloader: None,
        }
    }
}

unsafe fn read_jstring(env: *mut RawJNIEnv, field_ptr: *mut jstring) -> Option<String> {
    if field_ptr.is_null() {
        return None;
    }
    let jstr = *field_ptr;
    if jstr.is_null() {
        return None;
    }
    let fns = *env;
    let chars = ((*fns).v1_6.GetStringUTFChars)(env, jstr, std::ptr::null_mut());
    if chars.is_null() {
        return None;
    }
    let s = CStr::from_ptr(chars as *const c_char)
        .to_string_lossy()
        .into_owned();
    ((*fns).v1_6.ReleaseStringUTFChars)(env, jstr, chars);
    Some(s)
}

/// Read dex.list and validate sequential ordering (classes.dex, classes2.dex, ...).
fn read_dex_list(mod_fd: RawFd, rel_path: &str) -> Vec<String> {
    let path_c = match std::ffi::CString::new(rel_path) {
        Ok(s) => s,
        Err(_) => return Vec::new(),
    };
    let fd = unsafe {
        libc::openat(
            mod_fd,
            path_c.as_ptr(),
            libc::O_RDONLY | libc::O_CLOEXEC | libc::O_NOFOLLOW,
        )
    };
    if fd < 0 {
        return Vec::new();
    }
    let mut bytes = Vec::new();
    let mut buf = [0u8; 4096];
    loop {
        let n = unsafe { libc::read(fd, buf.as_mut_ptr().cast(), buf.len()) };
        if n == 0 {
            break;
        }
        if n < 0 {
            if std::io::Error::last_os_error().raw_os_error() == Some(libc::EINTR) {
                continue;
            }
            break;
        }
        bytes.extend_from_slice(&buf[..n as usize]);
    }
    unsafe { libc::close(fd) };
    let names: Vec<String> = String::from_utf8_lossy(&bytes)
        .lines()
        .map(str::trim)
        .filter(|l| !l.is_empty())
        .map(str::to_owned)
        .collect();
    for (i, name) in names.iter().enumerate() {
        let expected = (i + 1) as u32;
        if dex_name_order(name) != Some(expected) {
            loge!(
                "Zygisk: dex.list entry '{}' is out of order (expected {})",
                name,
                expected
            );
            return Vec::new();
        }
    }
    names
}

fn dex_name_order(name: &str) -> Option<u32> {
    if name == "classes.dex" {
        return Some(1);
    }
    let middle = name.strip_prefix("classes")?.strip_suffix(".dex")?;
    if middle.is_empty() {
        return None;
    }
    middle.parse::<u32>().ok().filter(|&n| n >= 2)
}

// ── Target allow-list (pre-filter before payload load / JVM init) ─────────────

const SUPPORTED_ROOTS: &[&str] = &[
    "com.tencent.mm",
    "com.tencent.mobileqq",
    "com.tencent.tim",
    "com.tencent.wework",
    "com.alibaba.android.rimet",
    "com.airchina.wecompro",
    "com.zwfw.YueZhengYi",
    "cn.powerchina.pact",
    "com.cscec.portal",
    "com.xingin.xhs",
    "com.xunmeng.pinduoduo",
];

fn is_supported_process(nice_name: &str, uid: i32) -> bool {
    let app_id = uid.rem_euclid(100_000);
    if (90_000..=99_999).contains(&app_id) {
        return false;
    }
    let root = nice_name.split(':').next().unwrap_or("");
    SUPPORTED_ROOTS.contains(&root)
}

fn host_uses_dexkit(root: &str) -> bool {
    matches!(
        root,
        "com.tencent.mm"
            | "com.alibaba.android.rimet"
            | "com.xunmeng.pinduoduo"
            | "com.airchina.wecompro"
            | "com.zwfw.YueZhengYi"
            | "cn.powerchina.pact"
            | "com.cscec.portal"
    )
}

#[cfg(target_pointer_width = "64")]
const DEXKIT_REL_PATH: &str = "payload/libdexkit64.so";
#[cfg(target_pointer_width = "32")]
const DEXKIT_REL_PATH: &str = "payload/libdexkit32.so";

const DEFAULT_ENABLED_ROOTS: &[&str] = &["com.tencent.mobileqq"];
const SCOPE_CONF_REL_PATH: &CStr = c"scope.conf";

fn parse_scope_conf(text: &str) -> Vec<&str> {
    text.lines()
        .map(str::trim)
        .filter(|l| !l.is_empty() && !l.starts_with('#'))
        .collect()
}

fn is_root_enabled_from_conf(root: &str, conf_text: Option<&str>) -> bool {
    match conf_text {
        Some(text) => parse_scope_conf(text).contains(&root),
        None => DEFAULT_ENABLED_ROOTS.contains(&root),
    }
}

fn read_scope_conf(mod_fd: RawFd) -> Option<String> {
    let fd = unsafe {
        libc::openat(
            mod_fd,
            SCOPE_CONF_REL_PATH.as_ptr(),
            libc::O_RDONLY | libc::O_CLOEXEC | libc::O_NOFOLLOW,
        )
    };
    if fd < 0 {
        let err = std::io::Error::last_os_error();
        if err.raw_os_error() != Some(libc::ENOENT) {
            logw!("Zygisk: openat scope.conf failed: {err}");
        }
        return None;
    }
    let mut bytes = Vec::with_capacity(1024);
    let mut buf = [0u8; 1024];
    while bytes.len() < 16 * 1024 {
        let n = unsafe { libc::read(fd, buf.as_mut_ptr().cast(), buf.len()) };
        if n == 0 {
            break;
        }
        if n < 0 {
            let err = std::io::Error::last_os_error();
            if err.raw_os_error() == Some(libc::EINTR) {
                continue;
            }
            logw!("Zygisk: read scope.conf failed: {err}");
            unsafe { libc::close(fd) };
            return None;
        }
        bytes.extend_from_slice(&buf[..n as usize]);
    }
    unsafe { libc::close(fd) };
    Some(String::from_utf8_lossy(&bytes).into_owned())
}

// ── Lifecycle callbacks ───────────────────────────────────────────────────────

pub unsafe fn do_pre_app_specialize(module: &mut ImpPadModule, args: *mut AppSpecializeArgs) {
    if !(*args).is_child_zygote.is_null() && *(*args).is_child_zygote {
        (*module.api).set_option(DLCLOSE_MODULE_LIBRARY);
        return;
    }
    let nice_name = match read_jstring(module.env, (*args).nice_name) {
        Some(s) if !s.is_empty() && s.len() <= 255 => s,
        _ => {
            (*module.api).set_option(DLCLOSE_MODULE_LIBRARY);
            return;
        }
    };
    let uid = *(*args).uid;
    if !is_supported_process(&nice_name, uid) {
        (*module.api).set_option(DLCLOSE_MODULE_LIBRARY);
        return;
    }

    let root = nice_name.split(':').next().unwrap_or("");
    if matches!(root, "com.tencent.mm" | "com.xunmeng.pinduoduo") && nice_name != root {
        (*module.api).set_option(DLCLOSE_MODULE_LIBRARY);
        return;
    }

    let raw_mod_fd = (*module.api).get_module_dir();
    if raw_mod_fd < 0 {
        (*module.api).set_option(DLCLOSE_MODULE_LIBRARY);
        return;
    }
    // SAFETY: raw_mod_fd is a valid owned fd returned by Zygisk API.
    let mod_dir_fd = OwnedFd::from_raw_fd(raw_mod_fd);
    let scope_conf = read_scope_conf(mod_dir_fd.as_raw_fd());
    if !is_root_enabled_from_conf(root, scope_conf.as_deref()) {
        drop(mod_dir_fd);
        (*module.api).set_option(DLCLOSE_MODULE_LIBRARY);
        return;
    }

    if root == "com.tencent.mobileqq" {
        drop(mod_dir_fd);
        #[cfg(target_os = "android")]
        {
            let char_res = crate::prop_cow::override_property_cow(
                c"ro.build.characteristics",
                "tablet",
                |v| v.contains("tablet"),
            );
            let fold_res = crate::prop_cow::override_property_cow(
                c"persist.sys.muiltdisplay_type",
                "0",
                |v| v != "2",
            );
            logi!(
                "Zygisk: QQ zero-hook COW ({nice_name}) characteristics={char_res:?} muiltdisplay={fold_res:?}"
            );
        }
        (*module.api).set_option(DLCLOSE_MODULE_LIBRARY);
        return;
    }

    let app_data_dir = match read_jstring(module.env, (*args).app_data_dir) {
        Some(s) if !s.is_empty() => s,
        _ => {
            drop(mod_dir_fd);
            (*module.api).set_option(DLCLOSE_MODULE_LIBRARY);
            return;
        }
    };

    module.dex_names = read_dex_list(mod_dir_fd.as_raw_fd(), "payload/dex.list");
    if module.dex_names.is_empty() {
        loge!("Zygisk: empty or missing payload/dex.list");
        drop(mod_dir_fd);
        (*module.api).set_option(DLCLOSE_MODULE_LIBRARY);
        return;
    }

    module.module_dir_fd = Some(mod_dir_fd);
    module.data_dir = app_data_dir;
    module.process_name = nice_name;
    module.enabled = true;
}

pub unsafe fn do_post_app_specialize(module: &mut ImpPadModule, _args: *const AppSpecializeArgs) {
    if !module.enabled {
        return;
    }

    let mod_fd = match module.module_dir_fd.as_ref() {
        Some(f) => f.as_raw_fd(),
        None => return,
    };

    crate::payload::cleanup_legacy_code_cache(&module.data_dir);

    let mut dex_bufs: Vec<AlignedDexBuffer> = Vec::with_capacity(module.dex_names.len());
    for name in &module.dex_names {
        match crate::payload::read_module_file_aligned(
            mod_fd,
            &format!("payload/{name}"),
            64 * 1024 * 1024,
        ) {
            Some(buf) => dex_bufs.push(buf),
            None => {
                loge!("Zygisk: failed to load DEX payload {name}");
                module.module_dir_fd = None;
                return;
            }
        }
    }

    let root = module.process_name.split(':').next().unwrap_or("");
    let dexkit_handle = if host_uses_dexkit(root) {
        crate::payload::dlopen_module_library(mod_fd, DEXKIT_REL_PATH, 32 * 1024 * 1024)
    } else {
        std::ptr::null_mut()
    };

    // Release module directory fd immediately before running any Java code.
    module.module_dir_fd = None;

    let fns = *module.env;
    let sys_cl_class = ((*fns).v1_6.FindClass)(module.env, c"java/lang/ClassLoader".as_ptr());
    if sys_cl_class.is_null() {
        ((*fns).v1_6.ExceptionClear)(module.env);
        return;
    }
    let get_sys_id = ((*fns).v1_6.GetStaticMethodID)(
        module.env,
        sys_cl_class,
        c"getSystemClassLoader".as_ptr(),
        c"()Ljava/lang/ClassLoader;".as_ptr(),
    );
    if get_sys_id.is_null() {
        ((*fns).v1_6.ExceptionClear)(module.env);
        ((*fns).v1_6.DeleteLocalRef)(module.env, sys_cl_class);
        return;
    }
    let parent = ((*fns).v1_6.CallStaticObjectMethod)(module.env, sys_cl_class, get_sys_id);
    ((*fns).v1_6.DeleteLocalRef)(module.env, sys_cl_class);
    if parent.is_null() || ((*fns).v1_6.ExceptionCheck)(module.env) != JNI_FALSE {
        ((*fns).v1_6.ExceptionClear)(module.env);
        if !parent.is_null() {
            ((*fns).v1_6.DeleteLocalRef)(module.env, parent);
        }
        return;
    }

    let cl = crate::payload::build_dex_classloader(module.env, &dex_bufs, parent);
    ((*fns).v1_6.DeleteLocalRef)(module.env, parent);
    if cl.is_null() {
        loge!("Zygisk: failed to build InMemoryDexClassLoader");
        return;
    }
    // Pin direct ByteBuffer backing memory for the lifetime of the ClassLoader.
    module.dex_buffers = dex_bufs;

    let entry_cls = crate::natives::load_class_from_loader(
        module.env,
        cl,
        "io.github.ezta23x.impadultra.zygisk.ZygiskEntry",
    );
    if entry_cls.is_null() {
        loge!("Zygisk: ZygiskEntry class not found");
        ((*fns).v1_6.DeleteGlobalRef)(module.env, cl);
        module.dex_buffers.clear();
        return;
    }

    if !crate::natives::register_entry_natives(module.env, cl) {
        loge!("Zygisk: failed to register ZygiskEntry bootstrap JNI");
        ((*fns).v1_6.DeleteLocalRef)(module.env, entry_cls);
        ((*fns).v1_6.DeleteGlobalRef)(module.env, cl);
        module.dex_buffers.clear();
        return;
    }

    let dexkit_registered = if !dexkit_handle.is_null() {
        let ok = crate::natives::register_dexkit_natives(module.env, cl, dexkit_handle);
        crate::so_hider::hide_path("libdexkit");
        ok
    } else {
        false
    };

    let init_mid = ((*fns).v1_6.GetStaticMethodID)(
        module.env,
        entry_cls,
        c"init".as_ptr(),
        c"(Ljava/lang/String;Z)V".as_ptr(),
    );
    if init_mid.is_null() {
        loge!("Zygisk: ZygiskEntry.init method not found");
        ((*fns).v1_6.ExceptionClear)(module.env);
        ((*fns).v1_6.DeleteLocalRef)(module.env, entry_cls);
        ((*fns).v1_6.DeleteGlobalRef)(module.env, cl);
        module.dex_buffers.clear();
        return;
    }

    let process_name_c = std::ffi::CString::new(module.process_name.as_str()).unwrap_or_default();
    let j_process = ((*fns).v1_6.NewStringUTF)(module.env, process_name_c.as_ptr());
    if j_process.is_null() || ((*fns).v1_6.ExceptionCheck)(module.env) != JNI_FALSE {
        ((*fns).v1_6.ExceptionClear)(module.env);
        if !j_process.is_null() {
            ((*fns).v1_6.DeleteLocalRef)(module.env, j_process);
        }
        ((*fns).v1_6.DeleteLocalRef)(module.env, entry_cls);
        ((*fns).v1_6.DeleteGlobalRef)(module.env, cl);
        module.dex_buffers.clear();
        return;
    }

    let j_dexkit_ok = if dexkit_registered { JNI_TRUE } else { JNI_FALSE };
    ((*fns).v1_6.CallStaticVoidMethod)(module.env, entry_cls, init_mid, j_process, j_dexkit_ok);
    let failed = ((*fns).v1_6.ExceptionCheck)(module.env) != JNI_FALSE;
    if failed {
        ((*fns).v1_6.ExceptionDescribe)(module.env);
        ((*fns).v1_6.ExceptionClear)(module.env);
        loge!("Zygisk: ZygiskEntry.init failed");
    } else {
        logi!(
            "Zygisk: ZygiskEntry.init completed for {} (dexkit={})",
            module.process_name,
            dexkit_registered
        );
    }

    ((*fns).v1_6.DeleteLocalRef)(module.env, j_process);
    ((*fns).v1_6.DeleteLocalRef)(module.env, entry_cls);
    if failed {
        ((*fns).v1_6.DeleteGlobalRef)(module.env, cl);
        module.dex_buffers.clear();
        return;
    }

    module.module_classloader = Some(cl);
}

pub unsafe fn do_pre_server_specialize(module: &mut ImpPadModule, _args: *mut ServerSpecializeArgs) {
    (*module.api).set_option(DLCLOSE_MODULE_LIBRARY);
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn default_scope_enables_only_qq() {
        assert!(is_root_enabled_from_conf("com.tencent.mobileqq", None));
        assert!(!is_root_enabled_from_conf("com.tencent.mm", None));
        assert!(!is_root_enabled_from_conf("com.xingin.xhs", None));
    }

    #[test]
    fn explicit_empty_or_comment_scope_disables_all() {
        let empty = "";
        let comments = "# I'm Pad Ultra scope\n   # disabled all\n\n";
        assert!(!is_root_enabled_from_conf("com.tencent.mobileqq", Some(empty)));
        assert!(!is_root_enabled_from_conf("com.tencent.mobileqq", Some(comments)));
        assert!(!is_root_enabled_from_conf("com.tencent.mm", Some(comments)));
    }

    #[test]
    fn custom_scope_parses_comments_whitespace_and_multiple_apps() {
        let conf = "  # enabled targets\n com.tencent.mobileqq \n\ncom.xingin.xhs\n# com.tencent.mm\n";
        assert!(is_root_enabled_from_conf("com.tencent.mobileqq", Some(conf)));
        assert!(is_root_enabled_from_conf("com.xingin.xhs", Some(conf)));
        assert!(!is_root_enabled_from_conf("com.tencent.mm", Some(conf)));
        assert!(!is_root_enabled_from_conf("com.tencent.tim", Some(conf)));
    }
}
