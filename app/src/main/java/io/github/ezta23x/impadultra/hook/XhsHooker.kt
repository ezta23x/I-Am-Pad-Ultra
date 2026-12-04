package io.github.ezta23x.impadultra.hook

import android.util.Log
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.toClassOrNull
import io.github.ezta23x.impadultra.BuildConfig
import io.github.ezta23x.impadultra.core.AppHooker
import io.github.ezta23x.impadultra.core.afterApplicationAttach
import io.github.ezta23x.impadultra.core.hasAnyClass
import io.github.ezta23x.impadultra.core.hookAllToReturn
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface

internal class XhsHooker : AppHooker {

    override val name: String = "Xiaohongshu"

    companion object {
        private const val TAG = "${BuildConfig.APPLICATION_ID}.XHS"
        private const val TARGET_MODEL = "25097RP43C"
        private const val DEVICE_INFO_CONTAINER = "com.xingin.adaptation.device.DeviceInfoContainer"
    }

    override fun matchesPackage(packageName: String): Boolean =
        packageName.contains("com.xingin.xhs")

    override fun matchesClassLoader(classLoader: ClassLoader?): Boolean =
        classLoader.hasAnyClass(
            DEVICE_INFO_CONTAINER,
            "com.xingin.xhs.index.v2.IndexActivityV2",
        )

    override fun hook(
        module: XposedModule,
        param: XposedModuleInterface.PackageReadyParam,
        processName: String?,
    ) {
        if (DEVICE_INFO_CONTAINER.toClassOrNull(param.classLoader) != null) {
            installHooks(module, param.classLoader)
            return
        }

        module.afterApplicationAttach(param.classLoader, TAG) { context ->
            installHooks(module, context.classLoader)
        }
    }

    private fun installHooks(module: XposedModule, classLoader: ClassLoader) {
        runCatching {
            val clazz = DEVICE_INFO_CONTAINER.toClassOrNull(classLoader) ?: run {
                module.log(Log.WARN, TAG, "XHS DeviceInfoContainer not found")
                return
            }
            clazz.resolve().run {
                val deviceTypeMethods = method { name("getDeviceType") }.map { it.self }
                val savedDeviceTypeMethods = method { name("getSavedDeviceType") }.map { it.self }
                val accurateModelMethods = method { name("getDeviceAccurateModel") }.map { it.self }

                module.hookAllToReturn(deviceTypeMethods, "pad", protective = true)
                module.hookAllToReturn(savedDeviceTypeMethods, "pad", protective = true)
                module.hookAllToReturn(accurateModelMethods, TARGET_MODEL, protective = true)

                module.log(
                    Log.INFO,
                    TAG,
                    "Installed XHS pad hooks: getDeviceType=${deviceTypeMethods.size}, " +
                        "getSavedDeviceType=${savedDeviceTypeMethods.size}, " +
                        "getDeviceAccurateModel=${accurateModelMethods.size}, " +
                        "model=$TARGET_MODEL",
                )
            }
        }.onFailure {
            module.log(Log.ERROR, TAG, "Failed to install XHS hooks: ${it.stackTraceToString()}")
        }
    }
}
