package io.github.ezta23x.impadultra.hook

import android.content.Context
import android.os.Process
import android.util.Log
import io.github.ezta23x.impadultra.BuildConfig
import io.github.ezta23x.impadultra.core.AppHooker
import io.github.ezta23x.impadultra.core.DeviceSpoofer
import io.github.ezta23x.impadultra.core.afterApplicationAttach
import io.github.ezta23x.impadultra.core.hookAllToReturn
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import java.io.File

internal class TimHooker : AppHooker {

    override val name: String = "TIM"

    companion object {
        private const val TAG = "${BuildConfig.APPLICATION_ID}.TIM"
        private const val TARGET_MODEL = DeviceSpoofer.DEFAULT_TABLET_MODEL
        private const val BUGLY_PREFS_NAME = "BUGLY_COMMON_VALUES"
        private const val PANDORA_CACHE_PATH = "files/mmkv/Pandora"
        private const val PANDORA_CRC_PATH = "files/mmkv/Pandora.crc"
        private const val PAD_UTIL_CLASS = "com.tencent.common.config.PadUtil"
    }

    override fun matches(param: XposedModuleInterface.PackageReadyParam): Boolean =
        param.packageName == "com.tencent.tim"

    override fun hook(
        module: XposedModule,
        param: XposedModuleInterface.PackageReadyParam,
        processName: String?,
    ) {
        DeviceSpoofer.simulateTabletModel("Xiaomi", TARGET_MODEL)
        DeviceSpoofer.simulateTabletProperties(module)

        module.afterApplicationAttach(param.classLoader, TAG) { context ->
            if (processName == null || processName == param.packageName) {
                resetModelCacheIfNeeded(module, context)
            }
            hookPadUtilAsTablet(module, context.classLoader)
        }
    }

    private fun hookPadUtilAsTablet(module: XposedModule, classLoader: ClassLoader) {
        runCatching {
            val clazz = Class.forName(PAD_UTIL_CLASS, false, classLoader)
            val padMethods = clazz.declaredMethods.filter { m ->
                (m.returnType == Boolean::class.javaPrimitiveType ||
                    m.returnType == Boolean::class.javaObjectType) &&
                    m.name.contains("pad", ignoreCase = true)
            }.onEach { m ->
                m.isAccessible = true
            }
            if (padMethods.isEmpty()) {
                module.log(Log.INFO, TAG, "TIM PadUtil has no boolean 'pad' methods")
                return
            }
            module.hookAllToReturn(padMethods, true, protective = true)
            module.log(Log.INFO, TAG, "TIM PadUtil hooked ${padMethods.size} methods to return true")
        }.onFailure {
            module.log(Log.ERROR, TAG, "TIM PadUtil hook failed: ${it.stackTraceToString()}")
        }
    }

    private fun resetModelCacheIfNeeded(module: XposedModule, context: Context) {
        val prefs = context.getSharedPreferences(BUGLY_PREFS_NAME, Context.MODE_PRIVATE)
        val storedModel = prefs.getString("model", TARGET_MODEL)
        if (storedModel == TARGET_MODEL) return

        module.log(Log.INFO, TAG, "TIM stored model mismatch ($storedModel != $TARGET_MODEL), clearing cache")
        val appDataDir = context.applicationInfo.dataDir
        File(appDataDir, PANDORA_CACHE_PATH).deleteRecursively()
        File(appDataDir, PANDORA_CRC_PATH).deleteRecursively()
        Process.killProcess(Process.myPid())
    }
}
