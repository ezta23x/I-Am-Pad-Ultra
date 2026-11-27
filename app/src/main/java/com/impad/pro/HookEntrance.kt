package com.impad.pro

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Process
import android.util.Log
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.hasClass
import com.highcapable.kavaref.extension.toClass
import com.highcapable.kavaref.extension.toClassOrNull
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.wrap.DexMethod
import java.io.File
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.IdentityHashMap
import kotlin.coroutines.Continuation

class HookEntrance : XposedModule() {

    companion object {
        private const val TAG = BuildConfig.APPLICATION_ID
        private const val DEXKIT_PREFS_NAME = "IAMPAD_dexkit"
        private const val QQ_TARGET_MODEL = "23046RP50C"
        private const val XHS_TARGET_MODEL = "23046RP50C"
        private const val QQ_BUGLY_PREFS_NAME = "BUGLY_COMMON_VALUES"
        private const val QQ_PANDORA_CACHE_PATH = "files/mmkv/Pandora"
        private const val QQ_PANDORA_CRC_PATH = "files/mmkv/Pandora.crc"
        private const val QQ_PAD_UTIL_CLASS = "com.tencent.common.config.PadUtil"
        private const val QQ_QFIX_PROXY_CLASS = "com.tencent.common.app.QFixApplicationImplProxy"
    }

    private var methodCache: DexMethodCache? = null
    private val hookedQQLoaders = Collections.synchronizedSet(
        Collections.newSetFromMap(IdentityHashMap<ClassLoader, Boolean>())
    )

    @Suppress("SpellCheckingInspection")
    private val customWeWorkPackages = setOf(
        "com.airchina.wecompro",
        "com.zwfw.YueZhengYi",
        "com.cscec.portal",
        "cn.powerchina.pact"
    )

    private data class PackageRoute(
        val match: (XposedModuleInterface.PackageReadyParam) -> Boolean,
        val handle: (XposedModuleInterface.PackageReadyParam) -> Unit
    )

    private val packageRoutes = listOf(
        PackageRoute(
            match = { it.packageName.contains("com.tencent.mobileqq") },
            handle = { processQQStable(it) }
        ),
        PackageRoute(
            match = { it.packageName == "com.tencent.tim" },
            handle = { processTim() }
        ),
        PackageRoute(
            match = { it.packageName.contains("com.tencent.mm") },
            handle = { processWeChat() }
        ),
        PackageRoute(
            match = { it.packageName.contains("com.tencent.wework") },
            handle = { processWeWork() }
        ),
        PackageRoute(
            match = { it.packageName.contains("com.xingin.xhs") },
            handle = { processXhs(it.classLoader) }
        ),
        PackageRoute(
            match = ::isDingTalk,
            handle = { processDingTalk() }
        ),
        PackageRoute(
            match = { it.packageName == "com.xunmeng.pinduoduo" },
            handle = { processPdd() }
        ),
        PackageRoute(
            match = ::isCustomWeWork,
            handle = { processCustomWeWork() }
        )
    )

    override fun onPackageReady(param: XposedModuleInterface.PackageReadyParam) {
        packageRoutes.firstOrNull { it.match(param) }?.handle?.invoke(param)
    }

    /**
     * 100% 对齐 ImPad 1.1.3 源码的 QQ 实现：
     * 1. 仅在 com.tencent.mobileqq:MSF 进程生效，不修改机型/系统属性。
     * 2. 拦截 QFixApplicationImplProxy.attachBaseContext(Context) 获取真实业务 ClassLoader。
     * 3. 通过字符串锚点 ("PadUtil", "context is null") 精准定位静态 Context -> Enum(TABLET) 方法并 Hook 返回 TABLET。
     */
    private fun processQQStable(param: XposedModuleInterface.PackageReadyParam) {
        val currentProcess = runCatching { Application.getProcessName() }.getOrNull()
        if (currentProcess != "${param.packageName}:MSF") {
            return
        }

        val qfixClass = QQ_QFIX_PROXY_CLASS.toClassOrNull(param.classLoader)
        val attachMethod = runCatching {
            qfixClass?.getDeclaredMethod("attachBaseContext", Context::class.java)
        }.getOrNull()

        if (attachMethod != null) {
            hook(attachMethod).intercept { chain ->
                val result = chain.proceed()
                val context = chain.args.firstOrNull() as? Context
                val realLoader = context?.classLoader
                    ?: chain.thisObject?.javaClass?.classLoader
                if (realLoader != null) {
                    installQQTabletEnumHook(realLoader)
                }
                result
            }
            log(Log.INFO, TAG, "QQ(:MSF) QFix attachBaseContext hooked")
            return
        }

        // 兜底：若无 QFix 代理类则直接安装
        installQQTabletEnumHook(param.classLoader)
    }

    private fun installQQTabletEnumHook(classLoader: ClassLoader) {
        if (!hookedQQLoaders.add(classLoader)) return

        runCatching {
            System.loadLibrary("dexkit")
            DexKitBridge.create(classLoader, true).use { bridge ->
                val candidates = bridge.findMethod {
                    matcher {
                        modifiers(Modifier.STATIC)
                        paramCount(1)
                        paramTypes(Context::class.java)
                        usingStrings("PadUtil", "context is null")
                    }
                }

                for (methodData in candidates) {
                    val method = runCatching { methodData.getMethodInstance(classLoader) }.getOrNull()
                        ?: continue
                    if (tryHookTabletEnumMethod(method)) {
                        return
                    }
                }
            }
            log(Log.WARN, TAG, "QQ(:MSF) tablet enum getter not found")
        }.onFailure {
            hookedQQLoaders.remove(classLoader)
            log(Log.ERROR, TAG, "QQ(:MSF) tablet enum hook failed: ${it.stackTraceToString()}")
        }
    }

    private fun tryHookTabletEnumMethod(method: Method): Boolean {
        val returnType = method.returnType
        if (!returnType.isEnum) return false

        val tabletEnum = returnType.enumConstants?.singleOrNull {
            (it as? Enum<*>)?.name == "TABLET"
        } ?: return false

        method.isAccessible = true
        hookToReturn(method, tabletEnum)
        log(Log.INFO, TAG, "QQ(:MSF) hooked ${method.declaringClass.name}.${method.name} -> TABLET")
        return true
    }

    /**
     * TIM 保留原有的平板伪装逻辑
     */
    private fun processTim() {
        simulateTabletModel("Xiaomi", QQ_TARGET_MODEL)
        simulateTabletProperties()
        Application::class.java.resolve().firstMethod {
            name("onCreate")
        }.self.let { method ->
            hook(method).intercept { chain ->
                val context =
                    (chain.args.firstOrNull() as? Context) ?: (chain.thisObject as? Context)
                context?.let(::resetQQModelCacheIfNeeded)
                chain.proceed()
            }
        }
        afterApplicationAttach { context ->
            hookQQPadAsTablet(context.classLoader)
        }
    }

    private fun hookQQPadAsTablet(classLoader: ClassLoader) {
        runCatching {
            val clazz = Class.forName(QQ_PAD_UTIL_CLASS, false, classLoader)
            val padMethods = clazz.declaredMethods.filter { m ->
                m.returnType == Boolean::class.java && m.name.contains("pad", ignoreCase = true)
            }.map { m ->
                m.isAccessible = true
                m
            }
            if (padMethods.isEmpty()) {
                log(Log.INFO, TAG, "TIM PadUtil has no boolean 'pad' methods")
                return
            }
            hookAllToReturn(padMethods, true)
            log(Log.INFO, TAG, "TIM PadUtil hooked ${padMethods.size} methods to return true")
        }.onFailure {
            log(Log.ERROR, TAG, "TIM PadUtil hook failed: ${it.stackTraceToString()}")
        }
    }

    private fun processWeChat() = afterApplicationAttach { context ->
        hookDexMethodToReturn("checkLoginAsPad_method", context, true) {
            findMethod {
                excludePackages("android", "androidx", "com")
                matcher {
                    modifiers(Modifier.PUBLIC or Modifier.FINAL)
                    paramCount(3)
                    paramTypes(
                        String::class.java,
                        String::class.java,
                        Continuation::class.java
                    )
                    usingStrings(
                        "MicroMsg.CgiCheckLoginAsPad",
                        "/cgi-bin/micromsg-bin/checkloginaspad"
                    )
                }
            }.single().toDexMethod()
        }

        hookDexMethodToReturn("isFoldableDevice_method_v2", context, true) {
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
            }.single().toDexMethod()
        }
    }

    private fun processWeWork() = afterApplicationAttach { context ->
        hookAllToReturn(
            methods = "com.tencent.wework.foundation.impl.WeworkServiceImpl"
                .toClass(context.classLoader)
                .resolve()
                .method {
                    name { it.startsWith("isAndroidPad") }
                    returnType(Boolean::class)
                }.map { it.self },
            value = true
        )
    }

    private fun processDingTalk() = afterApplicationAttach { context ->
        hookDexMethodToReturn("isMultiLoginFoldableDevice_method", context, true) {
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

    private fun processCustomWeWork() = afterApplicationAttach { context ->
        hookDexMethodToReturn("isPadJudge_method", context, true) {
            findMethod {
                matcher {
                    declaredClass("com.tencent.wework.common.utils.WwUtil")
                    returnType(Boolean::class.javaPrimitiveType!!)
                    paramCount(0)
                    modifiers(Modifier.STATIC)
                    usingStrings(
                        "isPadJudge",
                        "isPadWhiteListFromServer", "isPadBlackListFromServer",
                        "isPadWhiteListFromLocal", "isPadBlackListFromLocal"
                    )
                }
            }.single().toDexMethod()
        }
    }

    private fun processPdd() = afterApplicationAttach { context ->
        runCatching {
            hookDexMethodToReturn("pdd_padDecision_method_v2", context, true) {
                val matches = findMethod {
                    matcher {
                        modifiers(Modifier.PUBLIC or Modifier.STATIC)
                        returnType(Boolean::class.javaPrimitiveType!!)
                        paramTypes(Context::class.java)
                        usingEqStrings(
                            "ro.build.characteristics",
                            "tablet"
                        )
                    }
                }
                log(Log.INFO, TAG, "PDD pad decision candidates=${matches.size}")
                matches.single().toDexMethod()
            }
        }.onFailure {
            log(Log.WARN, TAG, "PDD 平板判定 hook 安装失败(忽略): ${it.message}")
        }

        hookPddLoginRequest(context.classLoader)
        hookPddTicketExchange(context.classLoader)
        hookPddCredentialWrite(context.classLoader)
        hookPddTokenExpired(context.classLoader)
    }

    private fun processXhs(classLoader: ClassLoader) {
        runCatching {
            "com.xingin.adaptation.device.DeviceInfoContainer".toClass(classLoader).resolve().run {
                val deviceTypeMethods = method { name("getDeviceType") }.map { it.self }
                val savedDeviceTypeMethods = method { name("getSavedDeviceType") }.map { it.self }
                val accurateModelMethods = method { name("getDeviceAccurateModel") }.map { it.self }

                hookAllToReturn(deviceTypeMethods, "pad")
                hookAllToReturn(savedDeviceTypeMethods, "pad")
                hookAllToReturn(accurateModelMethods, XHS_TARGET_MODEL)

                log(
                    Log.INFO,
                    TAG,
                    "Installed XHS pad hooks: getDeviceType=${deviceTypeMethods.size}, " +
                        "getSavedDeviceType=${savedDeviceTypeMethods.size}, " +
                        "getDeviceAccurateModel=${accurateModelMethods.size}, " +
                        "model=$XHS_TARGET_MODEL"
                )
            }
        }.onFailure {
            log(Log.ERROR, TAG, "Failed to install XHS hooks: ${it.stackTraceToString()}")
        }
    }

    private fun hookDexMethodToReturn(
        cacheKey: String,
        context: Context,
        value: Any?,
        finder: DexKitBridge.() -> DexMethod
    ) {
        val classLoader = context.classLoader
        hookToReturn(requireMethodCache(context).findOrLoad(cacheKey, classLoader, finder), value)
    }

    private fun requireMethodCache(context: Context): DexMethodCache {
        methodCache?.let { return it }
        return DexMethodCache(
            module = this,
            prefs = context.getSharedPreferences(DEXKIT_PREFS_NAME, Context.MODE_PRIVATE)
        ).also { methodCache = it }
    }

    private fun resetQQModelCacheIfNeeded(context: Context) {
        val prefs = context.getSharedPreferences(QQ_BUGLY_PREFS_NAME, Context.MODE_PRIVATE)
        val storedMode = prefs.getString("model", QQ_TARGET_MODEL)
        if (storedMode == QQ_TARGET_MODEL) return

        log(Log.INFO, TAG, "TIM stored model not match, clear cache")
        val appDataDir = context.applicationInfo.dataDir
        File(appDataDir, QQ_PANDORA_CACHE_PATH).deleteRecursively()
        File(appDataDir, QQ_PANDORA_CRC_PATH).deleteRecursively()
        Process.killProcess(Process.myPid())
    }

    private fun isCustomWeWork(prp: XposedModuleInterface.PackageReadyParam): Boolean = prp.run {
        packageName in customWeWorkPackages || classLoader.hasClass("com.tencent.wework.common.utils.WwUtil")
    }

    private fun isDingTalk(prp: XposedModuleInterface.PackageReadyParam): Boolean = prp.run {
        packageName == "com.alibaba.android.rimet" || classLoader.hasClass("com.alibaba.android.rimet.LauncherApplication")
    }
}
