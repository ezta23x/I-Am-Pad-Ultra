package io.github.ezta23x.impadultra.hook

import com.highcapable.kavaref.extension.hasClass
import io.github.ezta23x.impadultra.BuildConfig
import io.github.ezta23x.impadultra.core.AppHooker
import io.github.ezta23x.impadultra.core.DexMethodCache
import io.github.ezta23x.impadultra.core.afterApplicationAttach
import io.github.ezta23x.impadultra.core.hookDexMethodToReturn
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import java.lang.reflect.Modifier

internal class CustomWeWorkHooker : AppHooker {

    override val name: String = "CustomWeWork"

    companion object {
        private const val TAG = "${BuildConfig.APPLICATION_ID}.CustomWeWork"

        @Suppress("SpellCheckingInspection")
        private val customPackages = setOf(
            "com.airchina.wecompro",
            "com.zwfw.YueZhengYi",
            "com.cscec.portal",
            "cn.powerchina.pact",
        )
    }

    override fun matches(param: XposedModuleInterface.PackageReadyParam): Boolean =
        param.packageName in customPackages ||
            param.classLoader.hasClass("com.tencent.wework.common.utils.WwUtil")

    override fun hook(
        module: XposedModule,
        param: XposedModuleInterface.PackageReadyParam,
        processName: String?,
    ) {
        module.afterApplicationAttach(param.classLoader, TAG) { context ->
            val cache = DexMethodCache(module, context)
            module.hookDexMethodToReturn(cache, "m_cw1", context.classLoader, true, protective = true) {
                findMethod {
                    matcher {
                        declaredClass("com.tencent.wework.common.utils.WwUtil")
                        returnType(Boolean::class.javaPrimitiveType!!)
                        paramCount(0)
                        modifiers(Modifier.STATIC)
                        usingStrings(
                            "isPadJudge",
                            "isPadWhiteListFromServer", "isPadBlackListFromServer",
                            "isPadWhiteListFromLocal", "isPadBlackListFromLocal",
                        )
                    }
                }.single().toDexMethod()
            }
        }
    }
}
