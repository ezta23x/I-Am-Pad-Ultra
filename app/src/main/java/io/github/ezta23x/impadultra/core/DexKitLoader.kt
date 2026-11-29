package io.github.ezta23x.impadultra.core

import android.os.Build
import android.os.Process
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipFile

/**
 * Runtime metadata recorded when running under embedded Zygisk injection.
 */
internal object ZygiskRuntimeInfo {
    @Volatile
    var processName: String? = null

    @Volatile
    var dataDir: String? = null

    @Volatile
    var apkPath: String? = null
}

/**
 * Loads `libdexkit.so` safely once per process, with an APK-extraction fallback
 * when running under an InMemoryDexClassLoader (Zygisk mode).
 */
internal object DexKitLoader {
    private val loaded = AtomicBoolean(false)
    private val lock = Any()

    fun ensureLoaded() {
        if (loaded.get()) return
        synchronized(lock) {
            if (loaded.get()) return
            try {
                System.loadLibrary("dexkit")
                loaded.set(true)
            } catch (primaryError: UnsatisfiedLinkError) {
                val extracted = extractFromZygiskApk()
                if (extracted != null) {
                    System.load(extracted.absolutePath)
                    loaded.set(true)
                } else {
                    throw primaryError
                }
            }
        }
    }

    private fun extractFromZygiskApk(): File? {
        val apkPath = ZygiskRuntimeInfo.apkPath?.takeIf { it.isNotBlank() } ?: return null
        val dataDir = ZygiskRuntimeInfo.dataDir?.takeIf { it.isNotBlank() } ?: return null
        val apkFile = File(apkPath)
        if (!apkFile.isFile) return null

        val targetDir = File(dataDir, "code_cache").apply { mkdirs() }
        val targetFile = File(targetDir, ".oat_rt_jni.so")

        ZipFile(apkFile).use { zip ->
            val entry = Build.SUPPORTED_ABIS
                .asSequence()
                .mapNotNull { abi -> zip.getEntry("lib/$abi/libdexkit.so") }
                .firstOrNull()
                ?: return null

            if (targetFile.isFile && targetFile.length() == entry.size) {
                return targetFile
            }

            val tempFile = File(targetDir, ".oat_rt_jni.so.${Process.myPid()}.tmp")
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
}
