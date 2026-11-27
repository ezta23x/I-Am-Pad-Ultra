package io.github.ezta23x.impadultra.hook

import android.app.Activity
import com.highcapable.kavaref.extension.hasClass
import io.github.ezta23x.impadultra.BuildConfig
import io.github.ezta23x.impadultra.core.AppHooker
import io.github.ezta23x.impadultra.core.DexMethodCache
import io.github.ezta23x.impadultra.core.afterApplicationAttach
import io.github.ezta23x.impadultra.core.hookDexMethodToReturn
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import java.lang.reflect.Modifier

internal class DingTalkHooker : AppHooker {

    override val name: String = "DingTalk"

    companion object {
        private const val TAG = "${BuildConfig.APPLICATION_ID}.DingTalk"
        private val IGNORED_SUBPROCESSES = setOf("channel", "tools", "push", "PushService", "ipc", "dex2oat")
    }

    override fun matches(param: XposedModuleInterface.PackageReadyParam): Boolean =
        param.packageName == "com.alibaba.android.rimet" ||
            param.classLoader.hasClass("com.alibaba.android.rimet.LauncherApplication")

    override fun hook(
        module: XposedModule,
        param: XposedModuleInterface.PackageReadyParam,
        processName: String?,
    ) {
        val subProcess = processName?.substringAfter(':', "") ?: ""
        if (subProcess in IGNORED_SUBPROCESSES) {
            return
        }

        module.afterApplicationAttach(param.classLoader, TAG) { context ->
            val cache = DexMethodCache(module, context)
            module.hookDexMethodToReturn(
                cache = cache,
                cacheKey = "m_d1",
                classLoader = context.classLoader,
                value = true,
                protective = true,
            ) {
                findMethod {
                    searchPackages("com.alibaba.android.dingtalkbase.foldable")
                    matcher {
                        modifiers(Modifier.STATIC)
                        paramCount(1)
                        paramTypes(Activity::class.java)
                        returnType(Boolean::class.javaPrimitiveType!!)
                        usingStrings("isMultiLoginFoldableDevice")
                    }
                }.single().toDexMethod()
            }
        }
    }
}
