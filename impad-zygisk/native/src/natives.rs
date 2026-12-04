// natives.rs — JNI native method registration
//
// Registers native methods for `ZygiskEntry`, `ArtHookBridge`, and `DexKit` via
// `RegisterNatives` so classes loaded from `InMemoryDexClassLoader` work without
// touching host `code_cache` or `System.loadLibrary`.

use crate::{loge, logi, logw};
use jni::sys::{
    JNI_FALSE, JNI_TRUE, JNIEnv as RawJNIEnv, JNINativeMethod, jboolean, jclass, jint, jlong,
    jobject,
};
use std::ffi::{CStr, CString, c_char, c_void};

// ── JNI helper: load class via ClassLoader.loadClass ─────────────────────────

pub(crate) unsafe fn load_class_from_loader(
    env: *mut RawJNIEnv,
    loader: jobject,
    dot_name: &str,
) -> jclass {
    let fns = *env;
    let Ok(jname) = CString::new(dot_name) else {
        return std::ptr::null_mut();
    };
    let jname_obj = ((*fns).v1_6.NewStringUTF)(env, jname.as_ptr());
    if jname_obj.is_null() {
        ((*fns).v1_6.ExceptionClear)(env);
        return std::ptr::null_mut();
    }
    let loader_cls = ((*fns).v1_6.GetObjectClass)(env, loader);
    if loader_cls.is_null() {
        ((*fns).v1_6.ExceptionClear)(env);
        ((*fns).v1_6.DeleteLocalRef)(env, jname_obj);
        return std::ptr::null_mut();
    }
    let mid = ((*fns).v1_6.GetMethodID)(
        env,
        loader_cls,
        c"loadClass".as_ptr(),
        c"(Ljava/lang/String;)Ljava/lang/Class;".as_ptr(),
    );
    if mid.is_null() {
        ((*fns).v1_6.ExceptionClear)(env);
        ((*fns).v1_6.DeleteLocalRef)(env, loader_cls);
        ((*fns).v1_6.DeleteLocalRef)(env, jname_obj);
        return std::ptr::null_mut();
    }
    let loaded = ((*fns).v1_6.CallObjectMethod)(env, loader, mid, jname_obj) as jclass;
    ((*fns).v1_6.DeleteLocalRef)(env, loader_cls);
    ((*fns).v1_6.DeleteLocalRef)(env, jname_obj);
    if ((*fns).v1_6.ExceptionCheck)(env) != JNI_FALSE {
        ((*fns).v1_6.ExceptionClear)(env);
        if !loaded.is_null() {
            ((*fns).v1_6.DeleteLocalRef)(env, loaded);
        }
        return std::ptr::null_mut();
    }
    loaded
}

// ── ArtHookBridge JNI implementations ────────────────────────────────────────

extern "C" fn jni_get_art_method(
    env: *mut RawJNIEnv,
    _class: jclass,
    executable: jobject,
) -> jlong {
    crate::art::get_art_method(env, executable) as jlong
}

extern "C" fn jni_hook_method(
    env: *mut RawJNIEnv,
    _class: jclass,
    target_art: jlong,
    backup_art: jlong,
    bridge_art: jlong,
    _hook_id: jlong,
) -> jint {
    crate::art::hook_method(
        env,
        target_art as usize,
        backup_art as usize,
        bridge_art as usize,
    ) as jint
}

extern "C" fn jni_unhook_method(
    env: *mut RawJNIEnv,
    _class: jclass,
    target_art: jlong,
    backup_art: jlong,
) -> jint {
    crate::art::unhook_method(env, target_art as usize, backup_art as usize) as jint
}

extern "C" fn jni_trust_dex_file(
    env: *mut RawJNIEnv,
    _class: jclass,
    dex_file: jobject,
) -> jboolean {
    if crate::art::trust_dex_file(env, dex_file) {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

extern "C" fn jni_allocate_instance(
    env: *mut RawJNIEnv,
    _class: jclass,
    target_class: jclass,
) -> jobject {
    crate::art::allocate_instance(env, target_class)
}

extern "C" fn jni_deoptimize_method(
    env: *mut RawJNIEnv,
    _class: jclass,
    target_art: jlong,
) -> jboolean {
    if crate::art::deoptimize_method(env, target_art as usize) {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

extern "C" fn jni_probe_interpreter_bridge(
    env: *mut RawJNIEnv,
    _class: jclass,
    executable: jobject,
) -> jboolean {
    if crate::art::probe_interpreter_bridge(env, executable) {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

// ── ZygiskEntry JNI implementations ──────────────────────────────────────────

unsafe fn get_class_loader(env: *mut RawJNIEnv, entry_class: jclass) -> jobject {
    let fns = *env;
    let class_cls = ((*fns).v1_6.FindClass)(env, c"java/lang/Class".as_ptr());
    if class_cls.is_null() {
        ((*fns).v1_6.ExceptionClear)(env);
        return std::ptr::null_mut();
    }
    let mid = ((*fns).v1_6.GetMethodID)(
        env,
        class_cls,
        c"getClassLoader".as_ptr(),
        c"()Ljava/lang/ClassLoader;".as_ptr(),
    );
    ((*fns).v1_6.DeleteLocalRef)(env, class_cls);
    if mid.is_null() {
        ((*fns).v1_6.ExceptionClear)(env);
        return std::ptr::null_mut();
    }
    let loader = ((*fns).v1_6.CallObjectMethod)(env, entry_class as jobject, mid);
    if ((*fns).v1_6.ExceptionCheck)(env) != JNI_FALSE {
        ((*fns).v1_6.ExceptionClear)(env);
        return std::ptr::null_mut();
    }
    loader
}

extern "C" fn jni_native_initialize(env: *mut RawJNIEnv, entry: jclass) -> jboolean {
    unsafe {
        if !crate::art::init(env) {
            loge!("Zygisk: ZygiskEntry.nativeInitialize: art_hook_init failed");
            return JNI_FALSE;
        }
        let loader = get_class_loader(env, entry);
        if loader.is_null() {
            return JNI_FALSE;
        }
        if !crate::art::trust_class_loader(env, loader) {
            loge!("Zygisk: ZygiskEntry.nativeInitialize: failed to trust ZygiskEntry loader");
            ((*(*env)).v1_6.DeleteLocalRef)(env, loader);
            return JNI_FALSE;
        }
        let ok = register_hook_bridge_natives(env, loader);
        if !ok {
            loge!("Zygisk: ZygiskEntry.nativeInitialize: failed to register ArtHookBridge");
        }
        ((*(*env)).v1_6.DeleteLocalRef)(env, loader);
        if ok { JNI_TRUE } else { JNI_FALSE }
    }
}

// ── DexKit JNI registration ──────────────────────────────────────────────────

struct DexKitNativeSpec {
    method_name: &'static CStr,
    signature: &'static CStr,
    symbol_name: &'static CStr,
    required: bool,
}

const DEXKIT_BRIDGE_SPECS: &[DexKitNativeSpec] = &[
    DexKitNativeSpec {
        method_name: c"nativeBatchFindClassUsingStrings",
        signature: c"(J[B)[B",
        symbol_name: c"Java_org_luckypray_dexkit_DexKitBridge_nativeBatchFindClassUsingStrings",
        required: false,
    },
    DexKitNativeSpec {
        method_name: c"nativeBatchFindMethodUsingStrings",
        signature: c"(J[B)[B",
        symbol_name: c"Java_org_luckypray_dexkit_DexKitBridge_nativeBatchFindMethodUsingStrings",
        required: false,
    },
    DexKitNativeSpec {
        method_name: c"nativeExportDexFile",
        signature: c"(JLjava/lang/String;)V",
        symbol_name: c"Java_org_luckypray_dexkit_DexKitBridge_nativeExportDexFile",
        required: false,
    },
    DexKitNativeSpec {
        method_name: c"nativeFieldGetMethods",
        signature: c"(JJ)[B",
        symbol_name: c"Java_org_luckypray_dexkit_DexKitBridge_nativeFieldGetMethods",
        required: false,
    },
    DexKitNativeSpec {
        method_name: c"nativeFieldPutMethods",
        signature: c"(JJ)[B",
        symbol_name: c"Java_org_luckypray_dexkit_DexKitBridge_nativeFieldPutMethods",
        required: false,
    },
    DexKitNativeSpec {
        method_name: c"nativeFindClass",
        signature: c"(J[B)[B",
        symbol_name: c"Java_org_luckypray_dexkit_DexKitBridge_nativeFindClass",
        required: false,
    },
    DexKitNativeSpec {
        method_name: c"nativeFindField",
        signature: c"(J[B)[B",
        symbol_name: c"Java_org_luckypray_dexkit_DexKitBridge_nativeFindField",
        required: false,
    },
    DexKitNativeSpec {
        method_name: c"nativeFindMethod",
        signature: c"(J[B)[B",
        symbol_name: c"Java_org_luckypray_dexkit_DexKitBridge_nativeFindMethod",
        required: true,
    },
    DexKitNativeSpec {
        method_name: c"nativeGetCallMethods",
        signature: c"(JJ)[B",
        symbol_name: c"Java_org_luckypray_dexkit_DexKitBridge_nativeGetCallMethods",
        required: false,
    },
    DexKitNativeSpec {
        method_name: c"nativeGetClassAnnotations",
        signature: c"(JJ)[B",
        symbol_name: c"Java_org_luckypray_dexkit_DexKitBridge_nativeGetClassAnnotations",
        required: false,
    },
    DexKitNativeSpec {
        method_name: c"nativeGetClassByIds",
        signature: c"(J[J)[B",
        symbol_name: c"Java_org_luckypray_dexkit_DexKitBridge_nativeGetClassByIds",
        required: false,
    },
    DexKitNativeSpec {
        method_name: c"nativeGetClassData",
        signature: c"(JLjava/lang/String;)[B",
        symbol_name: c"Java_org_luckypray_dexkit_DexKitBridge_nativeGetClassData",
        required: false,
    },
    DexKitNativeSpec {
        method_name: c"nativeGetDexNum",
        signature: c"(J)I",
        symbol_name: c"Java_org_luckypray_dexkit_DexKitBridge_nativeGetDexNum",
        required: false,
    },
    DexKitNativeSpec {
        method_name: c"nativeGetFieldAnnotations",
        signature: c"(JJ)[B",
        symbol_name: c"Java_org_luckypray_dexkit_DexKitBridge_nativeGetFieldAnnotations",
        required: false,
    },
    DexKitNativeSpec {
        method_name: c"nativeGetFieldByIds",
        signature: c"(J[J)[B",
        symbol_name: c"Java_org_luckypray_dexkit_DexKitBridge_nativeGetFieldByIds",
        required: false,
    },
    DexKitNativeSpec {
        method_name: c"nativeGetFieldData",
        signature: c"(JLjava/lang/String;)[B",
        symbol_name: c"Java_org_luckypray_dexkit_DexKitBridge_nativeGetFieldData",
        required: false,
    },
    DexKitNativeSpec {
        method_name: c"nativeGetInvokeMethods",
        signature: c"(JJ)[B",
        symbol_name: c"Java_org_luckypray_dexkit_DexKitBridge_nativeGetInvokeMethods",
        required: false,
    },
    DexKitNativeSpec {
        method_name: c"nativeGetMethodAnnotations",
        signature: c"(JJ)[B",
        symbol_name: c"Java_org_luckypray_dexkit_DexKitBridge_nativeGetMethodAnnotations",
        required: false,
    },
    DexKitNativeSpec {
        method_name: c"nativeGetMethodByIds",
        signature: c"(J[J)[B",
        symbol_name: c"Java_org_luckypray_dexkit_DexKitBridge_nativeGetMethodByIds",
        required: false,
    },
    DexKitNativeSpec {
        method_name: c"nativeGetMethodData",
        signature: c"(JLjava/lang/String;)[B",
        symbol_name: c"Java_org_luckypray_dexkit_DexKitBridge_nativeGetMethodData",
        required: false,
    },
    DexKitNativeSpec {
        method_name: c"nativeGetMethodOpCodes",
        signature: c"(JJ)[I",
        symbol_name: c"Java_org_luckypray_dexkit_DexKitBridge_nativeGetMethodOpCodes",
        required: false,
    },
    DexKitNativeSpec {
        method_name: c"nativeGetMethodUsingFields",
        signature: c"(JJ)[B",
        symbol_name: c"Java_org_luckypray_dexkit_DexKitBridge_nativeGetMethodUsingFields",
        required: false,
    },
    DexKitNativeSpec {
        method_name: c"nativeGetMethodUsingStrings",
        signature: c"(JJ)[Ljava/lang/String;",
        symbol_name: c"Java_org_luckypray_dexkit_DexKitBridge_nativeGetMethodUsingStrings",
        required: false,
    },
    DexKitNativeSpec {
        method_name: c"nativeGetParameterAnnotations",
        signature: c"(JJ)[B",
        symbol_name: c"Java_org_luckypray_dexkit_DexKitBridge_nativeGetParameterAnnotations",
        required: false,
    },
    DexKitNativeSpec {
        method_name: c"nativeGetParameterNames",
        signature: c"(JJ)[Ljava/lang/String;",
        symbol_name: c"Java_org_luckypray_dexkit_DexKitBridge_nativeGetParameterNames",
        required: false,
    },
    DexKitNativeSpec {
        method_name: c"nativeInitDexKit",
        signature: c"(Ljava/lang/String;)J",
        symbol_name: c"Java_org_luckypray_dexkit_DexKitBridge_nativeInitDexKit",
        required: false,
    },
    DexKitNativeSpec {
        method_name: c"nativeInitDexKitByBytesArray",
        signature: c"([[B)J",
        symbol_name: c"Java_org_luckypray_dexkit_DexKitBridge_nativeInitDexKitByBytesArray",
        required: false,
    },
    DexKitNativeSpec {
        method_name: c"nativeInitDexKitByClassLoader",
        signature: c"(Ljava/lang/ClassLoader;Z)J",
        symbol_name: c"Java_org_luckypray_dexkit_DexKitBridge_nativeInitDexKitByClassLoader",
        required: true,
    },
    DexKitNativeSpec {
        method_name: c"nativeInitFullCache",
        signature: c"(J)V",
        symbol_name: c"Java_org_luckypray_dexkit_DexKitBridge_nativeInitFullCache",
        required: false,
    },
    DexKitNativeSpec {
        method_name: c"nativeRelease",
        signature: c"(J)V",
        symbol_name: c"Java_org_luckypray_dexkit_DexKitBridge_nativeRelease",
        required: true,
    },
    DexKitNativeSpec {
        method_name: c"nativeSetThreadNum",
        signature: c"(JI)V",
        symbol_name: c"Java_org_luckypray_dexkit_DexKitBridge_nativeSetThreadNum",
        required: false,
    },
];

const NATIVE_REFLECT_SPECS: &[DexKitNativeSpec] = &[
    DexKitNativeSpec {
        method_name: c"getReflectedField",
        signature: c"(Ljava/lang/Class;Ljava/lang/String;Ljava/lang/String;Ljava/lang/Boolean;)Ljava/lang/reflect/Field;",
        symbol_name: c"Java_org_luckypray_dexkit_util_NativeReflect_getReflectedField",
        required: false,
    },
    DexKitNativeSpec {
        method_name: c"getReflectedMethod",
        signature: c"(Ljava/lang/Class;Ljava/lang/String;Ljava/lang/String;Ljava/lang/Boolean;)Ljava/lang/reflect/Member;",
        symbol_name: c"Java_org_luckypray_dexkit_util_NativeReflect_getReflectedMethod",
        required: true,
    },
];

unsafe fn register_static_native_specs(
    env: *mut RawJNIEnv,
    class_loader: jobject,
    class_name: &str,
    so_handle: *mut c_void,
    specs: &[DexKitNativeSpec],
) -> (usize, bool) {
    let fns = *env;
    let cls = load_class_from_loader(env, class_loader, class_name);
    if cls.is_null() {
        loge!("Zygisk: failed to load {class_name}");
        return (0, false);
    }

    let mut registered = 0usize;
    let mut all_required_ok = true;

    for spec in specs {
        let mid = ((*fns).v1_6.GetStaticMethodID)(
            env,
            cls,
            spec.method_name.as_ptr(),
            spec.signature.as_ptr(),
        );
        if mid.is_null() {
            ((*fns).v1_6.ExceptionClear)(env);
            if spec.required {
                loge!(
                    "Zygisk: missing required JNI method {class_name}.{:?}",
                    spec.method_name
                );
                all_required_ok = false;
            }
            continue;
        }

        let fn_ptr = libc::dlsym(so_handle, spec.symbol_name.as_ptr());
        if fn_ptr.is_null() {
            logw!("Zygisk: missing symbol {:?}", spec.symbol_name);
            if spec.required {
                all_required_ok = false;
            }
            continue;
        }

        let mut entry = [JNINativeMethod {
            name: spec.method_name.as_ptr() as *mut c_char,
            signature: spec.signature.as_ptr() as *mut c_char,
            fnPtr: fn_ptr,
        }];
        let rc = ((*fns).v1_6.RegisterNatives)(env, cls, entry.as_mut_ptr(), 1);
        if rc == 0 {
            registered += 1;
        } else {
            ((*fns).v1_6.ExceptionClear)(env);
            loge!(
                "Zygisk: RegisterNatives failed for {class_name}.{:?}: {rc}",
                spec.method_name
            );
            if spec.required {
                all_required_ok = false;
            }
        }
    }

    ((*fns).v1_6.DeleteLocalRef)(env, cls);
    (registered, all_required_ok)
}

/// Bind `libdexkit.so` JNI symbols directly onto the `InMemoryDexClassLoader` classes.
pub unsafe fn register_dexkit_natives(
    env: *mut RawJNIEnv,
    class_loader: jobject,
    dexkit_handle: *mut c_void,
) -> bool {
    if dexkit_handle.is_null() {
        return false;
    }
    let (bridge_count, bridge_ok) = register_static_native_specs(
        env,
        class_loader,
        "org.luckypray.dexkit.DexKitBridge",
        dexkit_handle,
        DEXKIT_BRIDGE_SPECS,
    );
    let (reflect_count, reflect_ok) = register_static_native_specs(
        env,
        class_loader,
        "org.luckypray.dexkit.util.NativeReflect",
        dexkit_handle,
        NATIVE_REFLECT_SPECS,
    );
    let ok = bridge_ok && reflect_ok && bridge_count > 0;
    logi!(
        "Zygisk: DexKit RegisterNatives bridge={bridge_count} reflect={reflect_count} ok={ok}"
    );
    ok
}

// ── RegisterNatives ───────────────────────────────────────────────────────────

/// Register `ArtHookBridge` native methods.
pub unsafe fn register_hook_bridge_natives(env: *mut RawJNIEnv, class_loader: jobject) -> bool {
    let class = load_class_from_loader(
        env,
        class_loader,
        "io.github.ezta23x.impadultra.zygisk.ArtHookBridge",
    );
    if class.is_null() {
        loge!("Zygisk: failed to load ArtHookBridge class");
        return false;
    }

    let mut methods: [JNINativeMethod; 7] = [
        JNINativeMethod {
            name: c"nativeGetArtMethod".as_ptr() as *mut c_char,
            signature: c"(Ljava/lang/reflect/Executable;)J".as_ptr() as *mut c_char,
            fnPtr: jni_get_art_method as *mut c_void,
        },
        JNINativeMethod {
            name: c"nativeHookMethod".as_ptr() as *mut c_char,
            signature: c"(JJJJ)I".as_ptr() as *mut c_char,
            fnPtr: jni_hook_method as *mut c_void,
        },
        JNINativeMethod {
            name: c"nativeUnhookMethod".as_ptr() as *mut c_char,
            signature: c"(JJ)I".as_ptr() as *mut c_char,
            fnPtr: jni_unhook_method as *mut c_void,
        },
        JNINativeMethod {
            name: c"nativeTrustDexFile".as_ptr() as *mut c_char,
            signature: c"(Ldalvik/system/DexFile;)Z".as_ptr() as *mut c_char,
            fnPtr: jni_trust_dex_file as *mut c_void,
        },
        JNINativeMethod {
            name: c"nativeAllocateInstance".as_ptr() as *mut c_char,
            signature: c"(Ljava/lang/Class;)Ljava/lang/Object;".as_ptr() as *mut c_char,
            fnPtr: jni_allocate_instance as *mut c_void,
        },
        JNINativeMethod {
            name: c"nativeDeoptimizeMethod".as_ptr() as *mut c_char,
            signature: c"(J)Z".as_ptr() as *mut c_char,
            fnPtr: jni_deoptimize_method as *mut c_void,
        },
        JNINativeMethod {
            name: c"nativeProbeInterpreterBridge".as_ptr() as *mut c_char,
            signature: c"(Ljava/lang/reflect/Executable;)Z".as_ptr() as *mut c_char,
            fnPtr: jni_probe_interpreter_bridge as *mut c_void,
        },
    ];

    let fns = *env;
    let ret = ((*fns).v1_6.RegisterNatives)(env, class, methods.as_mut_ptr(), 7);
    ((*fns).v1_6.DeleteLocalRef)(env, class);
    if ret == 0 {
        logi!("Zygisk: ArtHookBridge natives registered");
        true
    } else {
        ((*fns).v1_6.ExceptionClear)(env);
        loge!("Zygisk: RegisterNatives(ArtHookBridge) failed: {ret}");
        false
    }
}

/// Register `ZygiskEntry` native methods.
pub unsafe fn register_entry_natives(env: *mut RawJNIEnv, class_loader: jobject) -> bool {
    let class = load_class_from_loader(
        env,
        class_loader,
        "io.github.ezta23x.impadultra.zygisk.ZygiskEntry",
    );
    if class.is_null() {
        loge!("Zygisk: failed to load ZygiskEntry class");
        return false;
    }

    let mut methods: [JNINativeMethod; 1] = [JNINativeMethod {
        name: c"nativeInitialize".as_ptr() as *mut c_char,
        signature: c"()Z".as_ptr() as *mut c_char,
        fnPtr: jni_native_initialize as *mut c_void,
    }];

    let fns = *env;
    let ret = ((*fns).v1_6.RegisterNatives)(env, class, methods.as_mut_ptr(), 1);
    ((*fns).v1_6.DeleteLocalRef)(env, class);
    if ret == 0 {
        logi!("Zygisk: ZygiskEntry natives registered");
        true
    } else {
        ((*fns).v1_6.ExceptionClear)(env);
        loge!("Zygisk: RegisterNatives(ZygiskEntry) failed: {ret}");
        false
    }
}
