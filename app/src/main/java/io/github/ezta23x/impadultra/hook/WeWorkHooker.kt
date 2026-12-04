package io.github.ezta23x.impadultra.hook

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.toClassOrNull
import io.github.ezta23x.impadultra.BuildConfig
import io.github.ezta23x.impadultra.core.AppHooker
import io.github.ezta23x.impadultra.core.afterApplicationAttach
import io.github.ezta23x.impadultra.core.hookAllToReturn
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface

internal class WeWorkHooker : AppHooker {

    override val name: String = "WeWork"

    companion object {
        private const val TAG = "${BuildConfig.APPLICATION_ID}.WeWork"
    }

    override fun matches(param: XposedModuleInterface.PackageReadyParam): Boolean =
        param.packageName == "com.tencent.wework" ||
            param.packageName.startsWith("com.tencent.wework.")

    override fun hook(
        module: XposedModule,
        param: XposedModuleInterface.PackageReadyParam,
        processName: String?,
    ) {
        module.afterApplicationAttach(param.classLoader, TAG) { context ->
            val serviceImpl = "com.tencent.wework.foundation.impl.WeworkServiceImpl"
                .toClassOrNull(context.classLoader)
                ?: return@afterApplicationAttach

            module.hookAllToReturn(
                methods = serviceImpl
                    .resolve()
                    .method {
                        name { it.startsWith("isAndroidPad") }
                        returnType(Boolean::class)
                    }.map { it.self },
                value = true,
                protective = true,
            )
        }
    }
}
