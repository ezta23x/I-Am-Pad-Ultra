package io.github.ezta23x.impadultra.hook

import android.annotation.SuppressLint
import android.os.Build
import android.util.Log
import io.github.ezta23x.impadultra.BuildConfig
import io.github.ezta23x.impadultra.core.AppHooker
import io.github.ezta23x.impadultra.core.DexMethodCache
import io.github.ezta23x.impadultra.core.PropCowNative
import io.github.ezta23x.impadultra.core.ZygiskRuntimeInfo
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Multi-brand tablet adapter shared by QQ (`com.tencent.mobileqq`) and TIM (`com.tencent.tim`):
 * - Leaves `PadUtil`, `Build`, `Settings`, `Pandora`, and `DexKit` untouched.
 * - Uses per-process `/dev/__properties__` Copy-On-Write (`ro.build.characteristics`,
 *   `persist.sys.muiltdisplay_type`, `ro.config.zui.devicetype`, `ro.vivo.device.type`)
 *   under both Zygisk (in `preAppSpecialize` + `dlclose`) and LSPosed (`libimpad_cow.so`),
 *   so mainstream devices need zero `SystemProperties` ART hooks.
 * - Falls back to `SystemProperties` or OEM system-service getters (`OplusFeatureConfigManager`,
 *   `FtDeviceInfo`, `EEBBK`) only when the device/ROM requires them.
 */
internal class QqHooker : AppHooker {

    override val name: String = "QQ/TIM"

    companion object {
        private const val TAG = "${BuildConfig.APPLICATION_ID}.QQ"
        internal val TARGET_PACKAGES = setOf(
            "com.tencent.mobileqq",
            "com.tencent.tim",
        )
        internal const val PROP_CHARACTERISTICS = "ro.build.characteristics"
        internal const val PROP_MULTI_DISPLAY_TYPE = "persist.sys.muiltdisplay_type"
        internal const val PROP_ZUI_DEVICE_TYPE = "ro.config.zui.devicetype"
        internal const val PROP_VIVO_DEVICE_TYPE = "ro.vivo.device.type"
        internal const val VALUE_TABLET = "tablet"
        internal const val VALUE_ZUI_PAD = "PAD"
        internal const val OPLUS_FEATURE_TABLET = "oplus.hardware.type.tablet"
        internal const val OPLUS_FEATURE_FOLD = "oplus.hardware.type.fold"
        internal const val EEBBK_FEATURE_PAD = "com.eebbk.features.pad"

        internal fun isTargetPackage(packageName: String?): Boolean =
            packageName != null && (
                packageName in TARGET_PACKAGES ||
                    packageName.startsWith("com.tencent.mobileqq.")
                )

        internal fun resolveStringPropertyOverride(key: String?): String? = when (key) {
            PROP_CHARACTERISTICS, PROP_VIVO_DEVICE_TYPE -> VALUE_TABLET
            PROP_ZUI_DEVICE_TYPE -> VALUE_ZUI_PAD
            else -> null
        }

        internal fun resolveIntPropertyOverride(key: String?): Int? =
            if (key == PROP_MULTI_DISPLAY_TYPE) 0 else null

        internal fun resolveOplusFeatureOverride(feature: String?): Boolean? = when (feature) {
            OPLUS_FEATURE_TABLET -> true
            OPLUS_FEATURE_FOLD -> false
            else -> null
        }

        internal fun needsJavaHookFallback(
            brand: String?,
            manufacturer: String?,
            charOk: Boolean,
            zuiOk: Boolean,
            vivoOk: Boolean,
            foldFailed: Boolean = false,
        ): Boolean {
            if (foldFailed) return true
            val b = brand.orEmpty().trim().lowercase()
            val m = manufacturer.orEmpty().trim().lowercase()
            if (b in setOf("oppo", "oneplus", "realme", "eebbk")) {
                return true
            }
            if (m == "vivo") {
                return !vivoOk
            }
            if (b == "lenovo") {
                return !zuiOk
            }
            return !charOk
        }

        internal fun needsSystemPropertiesHook(
            brand: String?,
            manufacturer: String?,
            charOk: Boolean,
            zuiOk: Boolean,
            vivoOk: Boolean,
            foldFailed: Boolean = false,
        ): Boolean {
            if (!charOk || foldFailed) return true
            val b = brand.orEmpty().trim().lowercase()
            val m = manufacturer.orEmpty().trim().lowercase()
            if (m == "vivo" && !vivoOk) return true
            if (b == "lenovo" && !zuiOk) return true
            return false
        }
    }

    private val hooked = AtomicBoolean(false)

    override fun matches(param: XposedModuleInterface.PackageReadyParam): Boolean =
        isTargetPackage(param.packageName)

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

        val hookSysProps = if (ZygiskRuntimeInfo.processName == null) {
            val cow = PropCowNative.applyPadProperties()
            if (cow.loaded) {
                module.log(
                    Log.INFO,
                    TAG,
                    "QQ LSPosed COW applied (${processName ?: "unknown"}): " +
                        "char=${cow.charOk} fold=${cow.foldOk} zui=${cow.zuiOk} " +
                        "vivo=${cow.vivoOk} foldFailed=${cow.foldFailed}",
                )
                if (!needsJavaHookFallback(
                        Build.BRAND,
                        Build.MANUFACTURER,
                        cow.charOk,
                        cow.zuiOk,
                        cow.vivoOk,
                        cow.foldFailed,
                    )
                ) {
                    module.log(Log.INFO, TAG, "QQ zero-hook COW active (${processName ?: "unknown"})")
                    return
                }
                needsSystemPropertiesHook(
                    Build.BRAND,
                    Build.MANUFACTURER,
                    cow.charOk,
                    cow.zuiOk,
                    cow.vivoOk,
                    cow.foldFailed,
                )
            } else {
                module.log(
                    Log.WARN,
                    TAG,
                    "QQ native COW unavailable, falling back to Java hooks (${processName ?: "unknown"})",
                )
                true
            }
        } else {
            true
        }

        var installedCount = 0
        if (hookSysProps) {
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
        }

        runCatching {
            @SuppressLint("PrivateApi")
            val oplusCls = Class.forName(
                "com.oplus.content.OplusFeatureConfigManager",
                false,
                param.classLoader,
            )
            val hasFeature = oplusCls.getDeclaredMethod("hasFeature", String::class.java)
            hasFeature.isAccessible = true
            module.hook(hasFeature)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val feature = chain.args.firstOrNull() as? String
                    resolveOplusFeatureOverride(feature) ?: chain.proceed()
                }
            installedCount++
        }

        runCatching {
            @SuppressLint("PrivateApi")
            val ftCls = Class.forName("android.util.FtDeviceInfo", false, param.classLoader)
            val getDeviceType = ftCls.getDeclaredMethod("getDeviceType")
            getDeviceType.isAccessible = true
            module.hook(getDeviceType)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { VALUE_TABLET }
            installedCount++
        }

        if ("EEBBK".equals(Build.BRAND, ignoreCase = true)) {
            runCatching {
                @SuppressLint("PrivateApi")
                val pmCls = Class.forName(
                    "android.app.ApplicationPackageManager",
                    false,
                    param.classLoader,
                )
                val hasSysFeature = pmCls.getDeclaredMethod("hasSystemFeature", String::class.java)
                hasSysFeature.isAccessible = true
                module.hook(hasSysFeature)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (chain.args.firstOrNull() == EEBBK_FEATURE_PAD) {
                            true
                        } else {
                            chain.proceed()
                        }
                    }
                installedCount++
            }
        }

        if (installedCount == 0) {
            hooked.set(false)
            module.log(Log.WARN, TAG, "QQ system-API hook installed 0 methods (${processName ?: "unknown"})")
        } else {
            module.log(
                Log.INFO,
                TAG,
                "QQ system-API hook installed ($installedCount methods, ${processName ?: "unknown"})",
            )
        }
    }

    private fun cleanupQqLegacyTraces(param: XposedModuleInterface.PackageReadyParam) {
        DexMethodCache.cleanupLegacyTraces(
            dataDir = param.applicationInfo.dataDir,
            removeMethodCache = true,
        )
    }
}
