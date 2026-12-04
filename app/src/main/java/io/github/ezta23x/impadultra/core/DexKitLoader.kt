package io.github.ezta23x.impadultra.core

import android.app.Application
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Runtime metadata recorded when running under embedded Zygisk injection.
 */
internal object ZygiskRuntimeInfo {
    @Volatile
    var processName: String? = null

    @Volatile
    var dexKitRegistered: Boolean = false

    val currentApplicationOnCreate: ThreadLocal<WeakReference<Application>?> = ThreadLocal()
}

/**
 * Loads `libdexkit.so` safely once per process.
 *
 * Under Zygisk v1.5+, `libdexkit.so` is loaded via `android_dlopen_ext(LIBRARY_FD)`
 * and bound with `RegisterNatives` before [ZygiskEntry.init], so no file is ever
 * extracted into host `code_cache`.
 */
internal object DexKitLoader {
    private val loaded = AtomicBoolean(false)
    private val lock = Any()

    fun ensureLoaded() {
        if (loaded.get()) return
        synchronized(lock) {
            if (loaded.get()) return
            if (ZygiskRuntimeInfo.dexKitRegistered) {
                loaded.set(true)
                return
            }
            System.loadLibrary("dexkit")
            loaded.set(true)
        }
    }
}
