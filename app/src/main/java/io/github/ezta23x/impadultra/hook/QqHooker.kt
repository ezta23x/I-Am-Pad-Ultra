package io.github.ezta23x.impadultra.hook

import android.annotation.SuppressLint
import android.util.Log
import io.github.ezta23x.impadultra.BuildConfig
import io.github.ezta23x.impadultra.core.AppHooker
import io.github.ezta23x.impadultra.core.DexMethodCache
import io.github.ezta23x.impadultra.core.ZygiskRuntimeInfo
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * LSPosed fallback QQ adapter for `1.4.2-pre`:
 * - Leaves `PadUtil`, `QFixApplicationImpl`, `Build`, `Settings`, `Pandora`, and `DexKit` untouched.
 * - Hooks ONLY `android.os.SystemProperties` for `ro.build.characteristics` and
 *   `persist.sys.muiltdisplay_type` across non-isolated `com.tencent.mobileqq` processes.
 *
 * NOTE: For zero-hook anti-detection (`"设备存在外挂或其他软件"`), prefer flashing the Zygisk ZIP
 * in KernelSU (which patches `/dev/__properties__` per-process via COW and `dlclose`s itself)
 * and leaving QQ UNCHECKED in LSPosed.
 */
internal class QqHooker : AppHooker {

    override val name: String = "QQ"

    companion object {
        private const val TAG = "${BuildConfig.APPLICATION_ID}.QQ"
        internal const val PROP_CHARACTERISTICS = "ro.build.characteristics"
        internal const val PROP_MULTI_DISPLAY_TYPE = "persist.sys.muiltdisplay_type"
        internal const val VALUE_TABLET = "tablet"

        internal fun resolveStringPropertyOverride(key: String?): String? =
            if (key == PROP_CHARACTERISTICS) VALUE_TABLET else null

        internal fun resolveIntPropertyOverride(key: String?): Int? =
            if (key == PROP_MULTI_DISPLAY_TYPE) 0 else null
    }

    private val hooked = AtomicBoolean(false)

    override fun matches(param: XposedModuleInterface.PackageReadyParam): Boolean =
        param.packageName.contains("com.tencent.mobileqq")

    override fun hook(
        module: XposedModule,
        param: XposedModuleInterface.PackageReadyParam,
        processName: String?,
    ) {
        if (processName == null || processName == param.packageName) {
            cleanupQqLegacyTraces(param)
        }

        if (!hooked.compareAndSet(false, true)) {
            return
        }

        var installedCount = 0
        runCatching {
            @SuppressLint("PrivateApi")
            val sysPropsClass = Class.forName("android.os.SystemProperties", false, param.classLoader)

            val stringHooker = { chain: XposedInterface.Chain ->
                val key = chain.args.firstOrNull() as? String
                resolveStringPropertyOverride(key) ?: chain.proceed()
            }

            runCatching {
                val getSingle = sysPropsClass.getDeclaredMethod("get", String::class.java)
                getSingle.isAccessible = true
                module.hook(getSingle)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(stringHooker)
                installedCount++
            }.onFailure {
                module.log(Log.WARN, TAG, "QQ hook SystemProperties.get(String) failed: ${it.message}")
            }

            runCatching {
                val getWithDef = sysPropsClass.getDeclaredMethod(
                    "get",
                    String::class.java,
                    String::class.java,
                )
                getWithDef.isAccessible = true
                module.hook(getWithDef)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(stringHooker)
                installedCount++
            }.onFailure {
                module.log(Log.WARN, TAG, "QQ hook SystemProperties.get(String,String) failed: ${it.message}")
            }

            runCatching {
                val getInt = sysPropsClass.getDeclaredMethod(
                    "getInt",
                    String::class.java,
                    Int::class.javaPrimitiveType,
                )
                getInt.isAccessible = true
                module.hook(getInt)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val key = chain.args.firstOrNull() as? String
                        resolveIntPropertyOverride(key) ?: chain.proceed()
                    }
                installedCount++
            }.onFailure {
                module.log(Log.WARN, TAG, "QQ hook SystemProperties.getInt(String,int) failed: ${it.message}")
            }
        }.onFailure {
            module.log(Log.WARN, TAG, "QQ SystemProperties hook failed: ${it.message}")
        }

        if (installedCount == 0) {
            hooked.set(false)
            module.log(Log.WARN, TAG, "QQ SystemProperties hook installed 0 methods (${processName ?: "unknown"})")
        } else {
            module.log(
                Log.INFO,
                TAG,
                "QQ SystemProperties hook installed ($installedCount methods, ${processName ?: "unknown"})",
            )
        }
    }

    private fun cleanupQqLegacyTraces(param: XposedModuleInterface.PackageReadyParam) {
        runCatching {
            val dataDir = param.applicationInfo.dataDir?.takeIf { it.isNotBlank() } ?: return
            val root = File(dataDir)
            val codeCache = File(root, "code_cache")
            val sharedPrefs = File(root, "shared_prefs")

            File(codeCache, ".oat_rt_prop.so").takeIf { it.exists() }?.delete()
            File(codeCache, DexMethodCache.CACHE_FILE_NAME).takeIf { it.exists() }?.delete()
            listOf(
                "IAMPAD_dexkit.xml",
                "IAMPAD_dexkit.bak",
                "IM_PAD_ULTRA_dexkit.xml",
                "IM_PAD_ULTRA_dexkit.bak",
            ).forEach { name ->
                File(sharedPrefs, name).takeIf { it.exists() }?.delete()
            }
            File(root, "files/impad").takeIf { it.exists() }?.deleteRecursively()

            if (ZygiskRuntimeInfo.apkPath == null) {
                File(codeCache, ".oat_rt_jni.so").takeIf { it.exists() }?.delete()
                File(root, "files/mmkv").listFiles()?.forEach { file ->
                    if (file.name.startsWith(".mmkv_rt_")) {
                        file.delete()
                    }
                }
            }
        }
    }
}
