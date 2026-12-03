package io.github.ezta23x.impadultra.hook

import android.content.Context
import android.util.Log
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.toClassOrNull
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
import java.lang.reflect.Executable
import java.lang.reflect.Modifier
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.Continuation

internal class WeChatHooker : AppHooker {

    override val name: String = "WeChat"

    companion object {
        private const val TAG = "${BuildConfig.APPLICATION_ID}.WeChat"
        private const val CALLERS_CACHE_KEY = "m_wc3"
        private const val STACK_INSPECT_DEPTH = 16
        private const val PUSH_PROCESS_SUFFIX = ":push"
        private const val TINKER_APPLICATION_CLASS = "com.tencent.tinker.loader.app.TinkerApplication"
        private const val DEFAULT_APP_LIKE_CLASS = "com.tencent.tinker.entry.DefaultApplicationLike"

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

        internal fun isSupportedWeChatProcess(processName: String?): Boolean =
            processName.isNullOrBlank() ||
                !processName.contains(':') ||
                processName.endsWith(PUSH_PROCESS_SUFFIX)

        internal fun isPushProcess(processName: String?): Boolean =
            processName != null && processName.endsWith(PUSH_PROCESS_SUFFIX)

        internal fun isPadAuthCallerClass(
            className: String,
            workerProfileClass: String?,
            loginUtilClass: String?,
            manualAuthClass: String? = null,
        ): Boolean {
            if (className.isBlank()) return false
            if (
                className == workerProfileClass ||
                className == loginUtilClass ||
                (manualAuthClass != null && className == manualAuthClass)
            ) {
                return true
            }
            return PAD_AUTH_PREFIXES.any { className.startsWith(it) }
        }

        internal fun shouldSpoofFoldableForStack(
            classNames: Sequence<String>,
            workerProfileClass: String?,
            loginUtilClass: String?,
            hookedUiClass: String? = null,
            manualAuthClass: String? = null,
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
                .any { isPadAuthCallerClass(it, workerProfileClass, loginUtilClass, manualAuthClass) }
        }
    }

    override fun matches(param: XposedModuleInterface.PackageReadyParam): Boolean =
        param.packageName.contains("com.tencent.mm")

    override fun hook(
        module: XposedModule,
        param: XposedModuleInterface.PackageReadyParam,
        processName: String?,
    ) {
        if (!isSupportedWeChatProcess(processName)) {
            return
        }
        attachBeforeWeChatStartup(module, param.classLoader) { context, classLoader ->
            val cache = DexMethodCache(module, context)

            runCatching {
                if (isPushProcess(processName)) {
                    val cachedFoldable = cache.tryLoadCached("m_w2", classLoader)
                    val cachedWorker = cache.tryLoadCached("m_w3", classLoader)
                    if (cachedFoldable != null) {
                        module.hookToReturn(cachedFoldable, true, protective = true)
                        val workerClass = cachedWorker?.declaringClass?.name
                        val foldableClass = cachedFoldable.declaringClass.name
                        val toDeoptimize = LinkedHashSet<Executable>()
                        if (cachedWorker != null) {
                            toDeoptimize.add(cachedWorker)
                        }
                        val cachedCallers = cache.tryLoadCachedCallers(CALLERS_CACHE_KEY, classLoader).orEmpty()
                        for (caller in cachedCallers) {
                            val cls = caller.declaringClass.name
                            if (cls == workerClass || cls == foldableClass) {
                                toDeoptimize.add(caller)
                            }
                        }
                        var deoptimized = 0
                        for (exec in toDeoptimize) {
                            if (runCatching { module.deoptimize(exec) }.getOrDefault(false)) {
                                deoptimized++
                            }
                        }
                        module.log(
                            Log.INFO,
                            TAG,
                            "WeChat :push hooked m_w2 from cache (deoptimized=$deoptimized/${toDeoptimize.size})",
                        )
                        return@runCatching
                    }
                }

                val finders = buildRequiredFinders()
                val optionalFinders = buildOptionalFinders()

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
                            val maCls = opt["m_w5"]?.declaringClass?.name
                            wpCls == null ||
                                luCls == null ||
                                isPadAuthCallerClass(callerCls, wpCls, luCls, maCls)
                        }
                    },
                )

                val isFoldableOrTablet = resolved.methods.getValue("m_w2")
                val workerProfileMethod = resolved.optionalMethods["m_w3"]
                val workerProfileClass = workerProfileMethod?.declaringClass?.name

                if (isPushProcess(processName)) {
                    module.hookToReturn(isFoldableOrTablet, true, protective = true)
                    var deoptimized = 0
                    if (workerProfileMethod != null &&
                        runCatching { module.deoptimize(workerProfileMethod) }.getOrDefault(false)
                    ) {
                        deoptimized++
                    }
                    if (workerProfileClass != null) {
                        for (caller in resolved.callers) {
                            if (caller.declaringClass.name == workerProfileClass &&
                                runCatching { module.deoptimize(caller) }.getOrDefault(false)
                            ) {
                                deoptimized++
                            }
                        }
                    }
                    module.log(
                        Log.INFO,
                        TAG,
                        "WeChat :push hooked m_w2 after scan (deoptimized=$deoptimized)",
                    )
                    return@runCatching
                }

                val checkLoginAsPad = resolved.methods.getValue("m_w1")
                val foldableUiClass = isFoldableOrTablet.declaringClass.name
                val loginUtilClass = resolved.optionalMethods["m_w4"]?.declaringClass?.name
                val manualAuthClass = resolved.optionalMethods["m_w5"]?.declaringClass?.name

                module.hookToReturn(checkLoginAsPad, true, protective = true)
                if (workerProfileClass != null && loginUtilClass != null) {
                    module.hook(isFoldableOrTablet)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val frames = Throwable().stackTrace.asSequence().map { it.className }
                            if (
                                shouldSpoofFoldableForStack(
                                    classNames = frames,
                                    workerProfileClass = workerProfileClass,
                                    loginUtilClass = loginUtilClass,
                                    hookedUiClass = foldableUiClass,
                                    manualAuthClass = manualAuthClass,
                                )
                            ) {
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
                        "manualAuth=${manualAuthClass != null}, deoptimized=$deoptimized/${resolved.callers.size})",
                )
            }.onFailure {
                module.log(Log.ERROR, TAG, "WeChat atomic pad hook skipped: ${it.message}")
            }
        }
    }

    /**
     * Installs WeChat hooks right after Tinker loads patch DEXes (`createDelegate`),
     * before `MMApplicationLike.onBaseContextAttached` dispatches startup tasks.
     */
    private fun attachBeforeWeChatStartup(
        module: XposedModule,
        hostClassLoader: ClassLoader,
        action: (Context, ClassLoader) -> Unit,
    ) {
        val invoked = AtomicBoolean(false)
        val runOnce: (Context, ClassLoader) -> Unit = { context, classLoader ->
            if (invoked.compareAndSet(false, true)) {
                runCatching { action(context, classLoader) }.onFailure {
                    module.log(Log.ERROR, TAG, "Failed to install WeChat hooks: ${it.message}")
                }
            }
        }

        val tinkerApplicationClass = TINKER_APPLICATION_CLASS.toClassOrNull(hostClassLoader)
        if (tinkerApplicationClass != null) {
            val tinkerAttach = tinkerApplicationClass.resolve()
                .method { name("onBaseContextAttached") }
                .firstOrNull()
                ?.self
            if (tinkerAttach != null) {
                runCatching { module.deoptimize(tinkerAttach) }
            }

            val createDelegate = tinkerApplicationClass.resolve()
                .method { name("createDelegate") }
                .firstOrNull()
                ?.self
            if (createDelegate != null) {
                runCatching {
                    module.hook(createDelegate)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val delegate = chain.proceed()
                            val context = (chain.thisObject as? Context)?.takeIf { it.classLoader != null }
                                ?: (chain.args.firstOrNull() as? Context)
                            val classLoader = delegate?.javaClass?.classLoader ?: context?.classLoader
                            if (context != null && classLoader != null) {
                                runOnce(context, classLoader)
                            }
                            delegate
                        }
                }.onFailure {
                    module.log(Log.WARN, TAG, "TinkerApplication.createDelegate hook failed: ${it.message}")
                }
            }

            val defaultAppLikeClass = DEFAULT_APP_LIKE_CLASS.toClassOrNull(hostClassLoader)
            val appLikeAttach = defaultAppLikeClass?.resolve()
                ?.method {
                    name("onBaseContextAttached")
                    parameters(Context::class)
                }
                ?.firstOrNull()
                ?.self
            if (appLikeAttach != null) {
                runCatching {
                    module.hook(appLikeAttach)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val appLike = chain.thisObject
                            val appContext = runCatching {
                                appLike?.javaClass?.getMethod("getApplication")?.invoke(appLike) as? Context
                            }.getOrNull()
                            val context = appContext ?: (chain.args.firstOrNull() as? Context)
                            val classLoader = appLike?.javaClass?.classLoader ?: context?.classLoader
                            if (context != null && classLoader != null) {
                                runOnce(context, classLoader)
                            }
                            chain.proceed()
                        }
                }.onFailure {
                    module.log(
                        Log.WARN,
                        TAG,
                        "DefaultApplicationLike.onBaseContextAttached hook failed: ${it.message}",
                    )
                }
            }
        }

        // Fallback for non-Tinker or atypical host builds sharing the single-invocation guard.
        module.afterApplicationAttach(hostClassLoader, TAG) { context ->
            runOnce(context, context.classLoader)
        }
    }

    private fun buildRequiredFinders(): LinkedHashMap<String, DexKitBridge.() -> DexMethod> =
        linkedMapOf(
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

    private fun buildOptionalFinders(): LinkedHashMap<String, DexKitBridge.() -> DexMethod?> =
        linkedMapOf(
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
            "m_w5" to {
                findMethod {
                    excludePackages("android", "androidx", "kotlin", "kotlinx")
                    matcher {
                        name("onSceneEnd")
                        paramCount(4)
                        returnType(Void.TYPE)
                        usingStrings("MicroMsg.AccountManualAuthUIC")
                    }
                }.singleOrNull()?.toDexMethod()
            },
        )
}
