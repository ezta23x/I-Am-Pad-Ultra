package io.github.ezta23x.impadultra.hook

import android.util.Log
import io.github.ezta23x.impadultra.BuildConfig
import io.github.ezta23x.impadultra.core.AppHooker
import io.github.ezta23x.impadultra.core.DexMethodCache
import io.github.ezta23x.impadultra.core.afterApplicationAttach
import io.github.ezta23x.impadultra.core.hookToReturn
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.wrap.DexMethod
import java.lang.reflect.Modifier
import kotlin.coroutines.Continuation

internal class WeChatHooker : AppHooker {

    override val name: String = "WeChat"

    companion object {
        private const val TAG = "${BuildConfig.APPLICATION_ID}.WeChat"
        private const val CALLERS_CACHE_KEY = "m_wc2"
        private const val STACK_INSPECT_DEPTH = 8

        private val HOOK_FRAME_PREFIXES = listOf(
            "io.github.ezta23x.impadultra.",
            "io.github.libxposed.",
            "de.robv.android.xposed.",
            "org.lsposed.",
            "LSPHooker_",
            "EdHooker_",
            "java.lang.reflect.",
            "java.lang.Thread",
            "java.lang.Throwable",
            "dalvik.system.",
        )

        private val PAD_AUTH_PREFIXES = listOf(
            "com.tencent.mm.plugin.account.",
            "com.tencent.mm.plugin.login_exdevice.",
            "com.tencent.mm.plugin.setting.ui.setting.SettingsSwitchAccount",
        )

        internal fun isPadAuthCallerClass(
            className: String,
            workerProfileClass: String?,
            loginUtilClass: String?,
        ): Boolean {
            if (className.isBlank()) return false
            if (className == workerProfileClass || className == loginUtilClass) return true
            return PAD_AUTH_PREFIXES.any { className.startsWith(it) }
        }

        internal fun shouldSpoofFoldableForStack(
            classNames: Sequence<String>,
            workerProfileClass: String?,
            loginUtilClass: String?,
            hookedUiClass: String? = null,
        ): Boolean {
            // Safe fallback on unfamiliar WeChat versions where anchor classes could not be resolved.
            if (workerProfileClass == null || loginUtilClass == null) {
                return true
            }
            return classNames
                .filter { name ->
                    name != hookedUiClass && HOOK_FRAME_PREFIXES.none { name.startsWith(it) }
                }
                .take(STACK_INSPECT_DEPTH)
                .any { isPadAuthCallerClass(it, workerProfileClass, loginUtilClass) }
        }
    }

    override fun matches(param: XposedModuleInterface.PackageReadyParam): Boolean =
        param.packageName.contains("com.tencent.mm")

    override fun hook(
        module: XposedModule,
        param: XposedModuleInterface.PackageReadyParam,
        processName: String?,
    ) {
        if (processName != null && processName.contains(':')) {
            return
        }
        module.afterApplicationAttach(param.classLoader, TAG) { context ->
            val cache = DexMethodCache(module, context)
            val classLoader = context.classLoader

            runCatching {
                val finders = linkedMapOf<String, DexKitBridge.() -> DexMethod>(
                    "m_w1" to {
                        findMethod {
                            excludePackages("android", "androidx", "com")
                            matcher {
                                modifiers(Modifier.PUBLIC or Modifier.FINAL)
                                paramCount(3)
                                paramTypes(
                                    String::class.java,
                                    String::class.java,
                                    Continuation::class.java,
                                )
                                usingStrings(
                                    "MicroMsg.CgiCheckLoginAsPad",
                                    "/cgi-bin/micromsg-bin/checkloginaspad",
                                )
                            }
                        }.singleOrNull()?.toDexMethod() ?: findMethod {
                            excludePackages("android", "androidx", "kotlin", "kotlinx")
                            matcher {
                                modifiers(Modifier.PUBLIC or Modifier.FINAL)
                                paramCount(3)
                                paramTypes(
                                    String::class.java,
                                    String::class.java,
                                    Continuation::class.java,
                                )
                                usingStrings(
                                    "MicroMsg.CgiCheckLoginAsPad",
                                    "/cgi-bin/micromsg-bin/checkloginaspad",
                                )
                            }
                        }.single().toDexMethod()
                    },
                    "m_w2" to {
                        findMethod {
                            searchPackages("com.tencent.mm.ui")
                            matcher {
                                modifiers(Modifier.PUBLIC or Modifier.STATIC)
                                paramCount(0)
                                usingStrings("royole", "tecno", "ro.os_foldable_screen_support")
                                returnType(Boolean::class.javaPrimitiveType!!)
                            }
                        }.singleOrNull()?.toDexMethod() ?: findMethod {
                            searchPackages("com.tencent.mm.ui")
                            matcher {
                                modifiers(Modifier.PUBLIC or Modifier.STATIC)
                                paramCount(0)
                                returnType(Boolean::class.javaPrimitiveType!!)
                                invokeMethods {
                                    add { usingStrings("royole") }
                                    add { usingStrings("ro.os_foldable_screen_support") }
                                }
                            }
                        }.singleOrNull()?.toDexMethod() ?: findMethod {
                            searchPackages("com.tencent.mm")
                            matcher {
                                modifiers(Modifier.PUBLIC or Modifier.STATIC)
                                paramCount(0)
                                returnType(Boolean::class.javaPrimitiveType!!)
                                usingStrings("inTabletEnv")
                            }
                        }.single().toDexMethod()
                    },
                )

                val optionalFinders = linkedMapOf<String, DexKitBridge.() -> DexMethod?>(
                    "m_w3" to {
                        findMethod {
                            searchPackages("com.tencent.mm.app")
                            matcher {
                                modifiers(Modifier.PUBLIC or Modifier.STATIC)
                                paramCount(1)
                                paramTypes(Int::class.javaPrimitiveType!!)
                                returnType(Void.TYPE)
                                usingStrings("pad-android-", "reset DEVICE_TYPE: %s")
                            }
                        }.singleOrNull()?.toDexMethod()
                    },
                    "m_w4" to {
                        findMethod {
                            excludePackages("android", "androidx", "kotlin", "kotlinx")
                            matcher {
                                modifiers(Modifier.PUBLIC or Modifier.STATIC)
                                paramCount(2)
                                returnType(Void.TYPE)
                                usingStrings("loginAsOtherDeviceBtn", "aspad")
                            }
                        }.singleOrNull()?.toDexMethod()
                    },
                )

                val resolved = cache.findOrLoadAllWithCallers(
                    classLoader = classLoader,
                    callersCacheKey = CALLERS_CACHE_KEY,
                    finders = finders,
                    optionalFinders = optionalFinders,
                    callerFilter = { key, targetMethod, callerCls, opt ->
                        if (key == "m_w1" || callerCls == targetMethod.declaringClass.name) {
                            true
                        } else {
                            val wpCls = opt["m_w3"]?.declaringClass?.name
                            val luCls = opt["m_w4"]?.declaringClass?.name
                            wpCls == null || luCls == null || isPadAuthCallerClass(callerCls, wpCls, luCls)
                        }
                    },
                )

                val checkLoginAsPad = resolved.methods.getValue("m_w1")
                val isFoldableOrTablet = resolved.methods.getValue("m_w2")
                val foldableUiClass = isFoldableOrTablet.declaringClass.name
                val workerProfileClass = resolved.optionalMethods["m_w3"]?.declaringClass?.name
                val loginUtilClass = resolved.optionalMethods["m_w4"]?.declaringClass?.name

                module.hookToReturn(checkLoginAsPad, true, protective = true)
                if (workerProfileClass != null && loginUtilClass != null) {
                    module.hook(isFoldableOrTablet)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val frames = Throwable().stackTrace.asSequence().map { it.className }
                            if (shouldSpoofFoldableForStack(frames, workerProfileClass, loginUtilClass, foldableUiClass)) {
                                true
                            } else {
                                chain.proceed()
                            }
                        }
                } else {
                    module.hookToReturn(isFoldableOrTablet, true, protective = true)
                }

                var deoptimized = 0
                for (caller in resolved.callers) {
                    if (runCatching { module.deoptimize(caller) }.getOrDefault(false)) {
                        deoptimized++
                    }
                }
                module.log(
                    Log.INFO,
                    TAG,
                    "WeChat hooked m_w1/m_w2 (scoped=${workerProfileClass != null && loginUtilClass != null}, " +
                        "deoptimized=$deoptimized/${resolved.callers.size})",
                )
            }.onFailure {
                module.log(Log.ERROR, TAG, "WeChat atomic pad hook skipped: ${it.message}")
            }
        }
    }
}
