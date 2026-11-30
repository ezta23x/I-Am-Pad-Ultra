package io.github.ezta23x.impadultra.hook

import android.content.Context
import android.util.Log
import com.highcapable.kavaref.extension.toClassOrNull
import io.github.ezta23x.impadultra.BuildConfig
import io.github.ezta23x.impadultra.core.AppHooker
import io.github.ezta23x.impadultra.core.DexKitLoader
import io.github.ezta23x.impadultra.core.DexMethodCache
import io.github.ezta23x.impadultra.core.ZygiskRuntimeInfo
import io.github.ezta23x.impadultra.core.afterApplicationAttach
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.result.FieldUsingType
import org.luckypray.dexkit.result.MethodData
import java.io.File
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Pure, zero-spoofing, zero-`.so` QQ adapter for dual-device tablet login (`subappid = 537406608`):
 * 1. Leaves `Build`, `SystemProperties`, `Settings`, `Pandora`, and native `.got` untouched so
 *    outer protocol metadata matches `FEKit` / `QIMEI` hardware telemetry cleanly.
 * 2. Hooks `PadUtil` directly via `Class.forName(..., initialize = false)` at `onPackageReady`
 *    across all non-isolated `com.tencent.mobileqq` processes (before `attachBaseContext` runs),
 *    avoiding `libdexkit.so` injection and preventing main/`:MSF` `PHONE`/`TABLET` protocol splits.
 */
internal class QqHooker : AppHooker {

    override val name: String = "QQ"

    companion object {
        private const val TAG = "${BuildConfig.APPLICATION_ID}.QQ"
        private const val CACHE_KEY = "m_q1"
        private val PAD_UTIL_CLASSES = listOf(
            "com.tencent.common.config.pad.PadUtil",
            "com.tencent.common.config.PadUtil",
        )
        private val QFIX_APP_CLASSES = listOf(
            "com.tencent.common.app.QFixApplicationImpl",
            "com.tencent.mobileqq.app.qfix.QFixApplication",
            "com.tencent.common.app.QFixApplicationImplProxy",
        )

        internal fun resolveTabletEnumConstant(method: Method): Any? {
            if (!Modifier.isStatic(method.modifiers)) return null
            if (!method.parameterTypes.contentEquals(arrayOf(Context::class.java))) return null
            val returnType = method.returnType
            if (!returnType.isEnum) return null
            return returnType.enumConstants?.singleOrNull {
                (it as? Enum<*>)?.name == "TABLET"
            }
        }

        internal fun resolveUniqueTabletGetter(clazz: Class<*>): Pair<Method, Any>? =
            clazz.declaredMethods
                .mapNotNull { method ->
                    resolveTabletEnumConstant(method)?.let { tablet -> method to tablet }
                }
                .singleOrNull()

        internal fun syncPadUtilCachedFields(
            padClass: Class<*>,
            enumType: Class<*>,
            tabletValue: Any,
        ) {
            runCatching {
                val enumFields = padClass.declaredFields.filter {
                    Modifier.isStatic(it.modifiers) &&
                        !Modifier.isFinal(it.modifiers) &&
                        it.type == enumType
                }
                if (enumFields.size == 1) {
                    enumFields[0].apply {
                        isAccessible = true
                        set(null, tabletValue)
                    }
                }

                val flagFields = padClass.declaredFields.filter {
                    Modifier.isStatic(it.modifiers) &&
                        it.type == AtomicBoolean::class.java
                }
                if (flagFields.size == 1) {
                    val field = flagFields[0].apply { isAccessible = true }
                    (field.get(null) as? AtomicBoolean)?.set(true)
                }
            }
        }
    }

    private val hookedLoaders = Collections.synchronizedSet(
        Collections.newSetFromMap(IdentityHashMap<ClassLoader, Boolean>()),
    )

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

        val directHooked = tryInstallDirectPadUtilHook(module, param.classLoader)

        val qfixClass = QFIX_APP_CLASSES.firstNotNullOfOrNull { name ->
            name.toClassOrNull(param.classLoader)
        }
        val attachMethod = findAttachBaseContextMethod(qfixClass)
        if (attachMethod != null) {
            module.hook(attachMethod)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    (chain.args.firstOrNull() as? Context)?.let { ctx ->
                        ctx.classLoader?.let { cl ->
                            if (!hookedLoaders.contains(cl)) {
                                installTabletEnumHook(module, ctx, cl)
                            }
                        }
                    }
                    val result = chain.proceed()
                    val ctx = chain.args.firstOrNull() as? Context
                    val cl = ctx?.classLoader ?: chain.thisObject?.javaClass?.classLoader
                    if (cl != null && !hookedLoaders.contains(cl)) {
                        installTabletEnumHook(module, ctx, cl)
                    }
                    result
                }
            module.log(
                Log.INFO,
                TAG,
                "QQ attachBaseContext hooked (${processName ?: "unknown"}, preHooked=$directHooked)",
            )
            return
        }

        if (!directHooked) {
            module.afterApplicationAttach(param.classLoader, TAG) { ctx ->
                val cl = ctx.classLoader ?: param.classLoader
                if (!hookedLoaders.contains(cl)) {
                    installTabletEnumHook(module, ctx, cl)
                }
            }
        }
    }

    private fun tryInstallDirectPadUtilHook(
        module: XposedModule,
        classLoader: ClassLoader,
    ): Boolean {
        if (hookedLoaders.contains(classLoader)) return true

        for (name in PAD_UTIL_CLASSES) {
            val padClass = runCatching { Class.forName(name, false, classLoader) }.getOrNull()
                ?: continue
            val (method, tabletEnum) = resolveUniqueTabletGetter(padClass) ?: continue
            if (!hookedLoaders.add(classLoader)) return true
            val ok = runCatching {
                hookPadUtilMethod(module, padClass, method, tabletEnum)
                module.log(
                    Log.INFO,
                    TAG,
                    "QQ direct hook ${padClass.name}.${method.name} -> TABLET (zero-so)",
                )
            }.onFailure {
                hookedLoaders.remove(classLoader)
                module.log(Log.WARN, TAG, "QQ direct hook failed: ${it.message}")
            }.isSuccess
            if (ok) return true
        }
        return false
    }

    private fun hookPadUtilMethod(
        module: XposedModule,
        padClass: Class<*>,
        method: Method,
        tabletEnum: Any,
    ) {
        val synced = AtomicBoolean(false)
        method.isAccessible = true
        module.hook(method)
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept {
                if (synced.compareAndSet(false, true)) {
                    syncPadUtilCachedFields(padClass, method.returnType, tabletEnum)
                }
                tabletEnum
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

    private fun findAttachBaseContextMethod(clazz: Class<*>?): Method? {
        var current = clazz
        while (current != null) {
            val found = runCatching {
                current.getDeclaredMethod("attachBaseContext", Context::class.java)
            }.getOrNull()
            if (found != null) return found
            current = current.superclass
        }
        return null
    }

    private fun installTabletEnumHook(
        module: XposedModule,
        context: Context?,
        classLoader: ClassLoader,
    ) {
        if (tryInstallDirectPadUtilHook(module, classLoader)) return
        if (!hookedLoaders.add(classLoader)) return

        runCatching {
            val cache = context?.let { DexMethodCache(module, it) }
            val cachedMethod = cache?.tryLoadCached(CACHE_KEY, classLoader)
            if (cachedMethod != null) {
                val cachedTablet = resolveTabletEnumConstant(cachedMethod)
                if (cachedTablet != null) {
                    hookPadUtilMethod(module, cachedMethod.declaringClass, cachedMethod, cachedTablet)
                    module.log(
                        Log.INFO,
                        TAG,
                        "QQ cached hook ${cachedMethod.declaringClass.name}.${cachedMethod.name} -> TABLET",
                    )
                    return
                }
                cache.invalidate(CACHE_KEY)
            }

            DexKitLoader.ensureLoaded()
            DexKitBridge.create(classLoader, true).use { bridge ->
                val anchorCandidates = bridge.findMethod {
                    matcher {
                        modifiers(Modifier.STATIC)
                        paramCount(1)
                        paramTypes(Context::class.java)
                        usingEqStrings("PadUtil", "context is null")
                    }
                }

                val resolvedPairs = anchorCandidates.mapNotNull { data ->
                    val method = runCatching { data.getMethodInstance(classLoader) }.getOrNull()
                        ?: return@mapNotNull null
                    val tablet = resolveTabletEnumConstant(method) ?: return@mapNotNull null
                    Triple(data, method, tablet)
                }

                if (resolvedPairs.isEmpty()) {
                    hookedLoaders.remove(classLoader)
                    module.log(Log.WARN, TAG, "QQ tablet enum getter not found (anchors=${anchorCandidates.size})")
                    return
                }

                val strictMatches = resolvedPairs.filter { (data, _, _) ->
                    matchesStrictQqDeviceRule(data)
                }

                val winner = when {
                    strictMatches.size == 1 -> strictMatches.single()
                    strictMatches.size > 1 -> {
                        hookedLoaders.remove(classLoader)
                        module.log(Log.WARN, TAG, "QQ ambiguous strict candidates=${strictMatches.size}, aborting")
                        return
                    }
                    resolvedPairs.size == 1 -> resolvedPairs.single()
                    else -> {
                        val padUtilNarrowed = resolvedPairs.filter { (_, method, _) ->
                            method.declaringClass.name in PAD_UTIL_CLASSES
                        }
                        if (padUtilNarrowed.size == 1) {
                            padUtilNarrowed.single()
                        } else {
                            hookedLoaders.remove(classLoader)
                            module.log(
                                Log.WARN,
                                TAG,
                                "QQ ambiguous fallback candidates=${resolvedPairs.size}, aborting",
                            )
                            return
                        }
                    }
                }

                val (winnerData, method, tabletEnum) = winner
                cache?.save(CACHE_KEY, winnerData.toDexMethod())
                hookPadUtilMethod(module, method.declaringClass, method, tabletEnum)
                module.log(
                    Log.INFO,
                    TAG,
                    "QQ hooked ${method.declaringClass.name}.${method.name} -> TABLET " +
                        "(strict=${strictMatches.size == 1})",
                )
            }
        }.onFailure {
            hookedLoaders.remove(classLoader)
            module.log(Log.ERROR, TAG, "QQ tablet enum hook failed: ${it.stackTraceToString()}")
        }
    }

    private fun matchesStrictQqDeviceRule(methodData: MethodData): Boolean {
        val owner = methodData.className
        val returnTypeName = methodData.returnTypeName
        val ownReads = methodData.usingFields.filter {
            it.usingType == FieldUsingType.Read && it.field.className == owner
        }
        val readsEnumField = ownReads.any { it.field.typeName == returnTypeName }
        val readsAtomicBoolean = ownReads.any {
            it.field.typeName == "java.util.concurrent.atomic.AtomicBoolean"
        }
        val invokesOwnContextInit = methodData.invokes.any { invoked ->
            invoked.className == owner &&
                invoked.paramTypeNames == listOf(Context::class.java.name) &&
                invoked.returnTypeName == "void"
        }
        return readsEnumField && readsAtomicBoolean && invokesOwnContextInit
    }
}
