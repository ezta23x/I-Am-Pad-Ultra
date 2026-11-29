package io.github.ezta23x.impadultra.core

import android.os.Build
import android.os.Process
import android.util.Log
import io.github.ezta23x.impadultra.BuildConfig
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipFile

/**
 * Loads `libimpad_native.so` once per target process and patches PLT/GOT entries of
 * host-owned native libraries (e.g., `libfekit.so`, `libqimei.so`, `libturing*.so`,
 * `libkernel.so`) for `__system_property_*`, `dlopen`, and `android_dlopen_ext`.
 */
internal object NativePropSpoofer {

    private const val TAG = "${BuildConfig.APPLICATION_ID}.NativeProp"
    private const val LIB_NAME = "impad_native"
    private const val EXTRACTED_SO_NAME = ".oat_rt_prop.so"

    private val installed = AtomicBoolean(false)
    private val runtimeHooked = AtomicBoolean(false)
    private val loadLock = Any()

    @Volatile
    private var libraryLoaded = false

    fun install(
        module: XposedModule,
        dataDir: String?,
        profile: DeviceSpoofer.TabletProfile = DeviceSpoofer.TabletProfile.XIAOMI_PAD_8,
    ) {
        if (!installed.compareAndSet(false, true)) return

        runCatching {
            ensureLibraryLoaded(dataDir)
            val overrides = profile.buildPropertyOverrides()
            val keys = overrides.keys.toTypedArray()
            val values = overrides.values.toTypedArray()
            val patchedSlots = nativeInstall(keys, values, dataDir)
            hookRuntimeLibraryLoads(module)
            module.log(
                Log.INFO,
                TAG,
                "Installed native property spoofer (${keys.size} keys, $patchedSlots slots patched)",
            )
        }.onFailure {
            installed.set(false)
            module.log(Log.WARN, TAG, "Native property spoofer unavailable: ${it.message}")
        }
    }

    fun refresh() {
        if (!libraryLoaded || !installed.get()) return
        runCatching {
            nativeRefresh()
        }
    }

    private fun hookRuntimeLibraryLoads(module: XposedModule) {
        if (!runtimeHooked.compareAndSet(false, true)) return
        runCatching {
            val methods = Runtime::class.java.declaredMethods.filter {
                it.name == "loadLibrary0" || it.name == "load0"
            }
            methods.forEach { method ->
                method.isAccessible = true
                module.hook(method)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val result = chain.proceed()
                        refresh()
                        result
                    }
            }
        }
    }

    private fun ensureLibraryLoaded(dataDir: String?) {
        if (libraryLoaded) return
        synchronized(loadLock) {
            if (libraryLoaded) return
            try {
                System.loadLibrary(LIB_NAME)
                libraryLoaded = true
            } catch (primaryError: UnsatisfiedLinkError) {
                val extracted = extractFromZygiskApk(dataDir)
                if (extracted != null) {
                    System.load(extracted.absolutePath)
                    libraryLoaded = true
                } else {
                    throw primaryError
                }
            }
        }
    }

    private fun extractFromZygiskApk(dataDir: String?): File? {
        val apkPath = ZygiskRuntimeInfo.apkPath?.takeIf { it.isNotBlank() } ?: return null
        val resolvedDataDir = dataDir?.takeIf { it.isNotBlank() }
            ?: ZygiskRuntimeInfo.dataDir?.takeIf { it.isNotBlank() }
            ?: return null
        val apkFile = File(apkPath)
        if (!apkFile.isFile) return null

        val targetDir = File(resolvedDataDir, "code_cache").apply { mkdirs() }
        val targetFile = File(targetDir, EXTRACTED_SO_NAME)

        ZipFile(apkFile).use { zip ->
            val entry = Build.SUPPORTED_ABIS
                .asSequence()
                .mapNotNull { abi -> zip.getEntry("lib/$abi/lib$LIB_NAME.so") }
                .firstOrNull()
                ?: return null

            if (targetFile.isFile && targetFile.length() == entry.size) {
                return targetFile
            }

            val tempFile = File(targetDir, "$EXTRACTED_SO_NAME.${Process.myPid()}.tmp")
            try {
                zip.getInputStream(entry).use { input ->
                    tempFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
                tempFile.setReadable(true, false)
                tempFile.setExecutable(true, false)
                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    targetFile.setReadable(true, false)
                    targetFile.setExecutable(true, false)
                }
            } finally {
                if (tempFile.exists()) {
                    tempFile.delete()
                }
            }
            return targetFile
        }
    }

    @JvmStatic
    private external fun nativeInstall(
        keys: Array<String>,
        values: Array<String>,
        dataDir: String?,
    ): Int

    @JvmStatic
    private external fun nativeRefresh(): Int
}
