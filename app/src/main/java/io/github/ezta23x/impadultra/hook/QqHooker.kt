package io.github.ezta23x.impadultra.hook

import android.content.ContentResolver
import android.content.Context
import android.util.Log
import com.highcapable.kavaref.extension.toClassOrNull
import io.github.ezta23x.impadultra.BuildConfig
import io.github.ezta23x.impadultra.core.AppHooker
import io.github.ezta23x.impadultra.core.DeviceSpoofer
import io.github.ezta23x.impadultra.core.DexKitLoader
import io.github.ezta23x.impadultra.core.DexMethodCache
import io.github.ezta23x.impadultra.core.NativePropSpoofer
import io.github.ezta23x.impadultra.core.afterApplicationAttach
import io.github.ezta23x.impadultra.core.hookToReturn
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.result.FieldUsingType
import org.luckypray.dexkit.result.MethodData
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * QQ adapter with coherent multi-process & multi-channel Xiaomi Pad 8 identity:
 * 1. Runs across all non-isolated `com.tencent.mobileqq` processes so main, `:MSF`, and
 *    security sub-processes observe identical device metadata.
 * 2. Spoofs Java (`Build`, `Build.getString`, `SystemProperties`, `Settings`), Native C
 *    (`__system_property_*` PLT/GOT for `libfekit.so`/`libqimei.so`/`libturing*.so`/`libkernel.so`),
 *    and Pandora (`DeviceInfoMonitor`) caches.
 * 3. Bridges `QFixApplicationImplProxy.attachBaseContext` (with `afterApplicationAttach` fallback)
 *    to hook the cached `PadUtil` `Context -> Enum(TABLET)` getter.
 */
internal class QqHooker : AppHooker {

    override val name: String = "QQ"

    companion object {
        private const val TAG = "${BuildConfig.APPLICATION_ID}.QQ"
        private const val CACHE_KEY = "m_q1"
        private const val QFIX_PROXY_CLASS = "com.tencent.common.app.QFixApplicationImplProxy"
        private const val PAD_UTIL_CLASS = "com.tencent.common.config.pad.PadUtil"
        private const val LEGACY_PAD_UTIL_CLASS = "com.tencent.common.config.PadUtil"
        private const val PANDORA_MONITOR_CLASS =
            "com.tencent.qmethod.pandoraex.monitor.DeviceInfoMonitor"

        internal fun resolveTabletEnumConstant(method: Method): Any? {
            if (!Modifier.isStatic(method.modifiers)) return null
            if (!method.parameterTypes.contentEquals(arrayOf(Context::class.java))) return null
            val returnType = method.returnType
            if (!returnType.isEnum) return null
            return returnType.enumConstants?.singleOrNull {
                (it as? Enum<*>)?.name == "TABLET"
            }
        }
    }

    private val hookedLoaders = Collections.synchronizedSet(
        Collections.newSetFromMap(IdentityHashMap<ClassLoader, Boolean>()),
    )
    private val pandoraHookedLoaders = Collections.synchronizedSet(
        Collections.newSetFromMap(IdentityHashMap<ClassLoader, Boolean>()),
    )

    override fun matches(param: XposedModuleInterface.PackageReadyParam): Boolean =
        param.packageName.contains("com.tencent.mobileqq")

    override fun hook(
        module: XposedModule,
        param: XposedModuleInterface.PackageReadyParam,
        processName: String?,
    ) {
        val profile = DeviceSpoofer.TabletProfile.XIAOMI_PAD_8
        val dataDir = runCatching { param.applicationInfo.dataDir }.getOrNull()
        DeviceSpoofer.installFullProfile(module, profile)
        NativePropSpoofer.install(module, dataDir, profile)

        val qfixClass = QFIX_PROXY_CLASS.toClassOrNull(param.classLoader)
        val attachMethod = findAttachBaseContextMethod(qfixClass)
        if (attachMethod != null) {
            val handled = AtomicBoolean(false)
            module.hook(attachMethod)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val isFirst = handled.compareAndSet(false, true)
                    val result = chain.proceed()
                    if (isFirst) {
                        val context = chain.args.firstOrNull() as? Context
                        val realLoader = context?.classLoader
                            ?: chain.thisObject?.javaClass?.classLoader
                        if (realLoader != null) {
                            onRuntimeClassLoaderReady(module, context, realLoader, profile)
                        } else {
                            module.log(Log.WARN, TAG, "QQ attachBaseContext completed without ClassLoader")
                        }
                    }
                    result
                }
            module.log(Log.INFO, TAG, "QQ QFix attachBaseContext hooked (${processName ?: "unknown"})")
            return
        }

        module.afterApplicationAttach(param.classLoader, TAG) { context ->
            onRuntimeClassLoaderReady(
                module,
                context,
                context.classLoader ?: param.classLoader,
                profile,
            )
        }
    }

    private fun onRuntimeClassLoaderReady(
        module: XposedModule,
        context: Context?,
        classLoader: ClassLoader,
        profile: DeviceSpoofer.TabletProfile,
    ) {
        NativePropSpoofer.refresh()
        installPandoraHooks(module, classLoader, profile)
        installTabletEnumHook(module, context, classLoader)
    }

    private fun installPandoraHooks(
        module: XposedModule,
        classLoader: ClassLoader,
        profile: DeviceSpoofer.TabletProfile,
    ) {
        if (!pandoraHookedLoaders.add(classLoader)) return
        val monitorClass = PANDORA_MONITOR_CLASS.toClassOrNull(classLoader) ?: return
        val propOverrides = profile.buildPropertyOverrides()

        runCatching {
            runCatching {
                val field = monitorClass.getDeclaredField("lastModel")
                field.isAccessible = true
                field.set(null, profile.model)
            }

            monitorClass.declaredMethods.forEach { method ->
                when {
                    method.name == "getModel" &&
                        method.parameterCount == 0 &&
                        method.returnType == String::class.java -> {
                        method.isAccessible = true
                        module.hookToReturn(method, profile.model, protective = true)
                    }

                    (method.name == "getSystemProperties" ||
                        method.name == "getStringFormSystemProperties") &&
                        method.parameterCount == 1 &&
                        method.parameterTypes[0] == String::class.java &&
                        method.returnType == String::class.java -> {
                        method.isAccessible = true
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val key = chain.args.firstOrNull() as? String
                                val override = key?.let(propOverrides::get)
                                override ?: chain.proceed()
                            }
                    }

                    (method.name == "getString" || method.name == "getStringSystem") &&
                        method.parameterCount == 2 &&
                        method.parameterTypes[0] == ContentResolver::class.java &&
                        method.parameterTypes[1] == String::class.java &&
                        method.returnType == String::class.java -> {
                        method.isAccessible = true
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val key = chain.args.getOrNull(1) as? String
                                if (key != null && key in DeviceSpoofer.DEVICE_NAME_SETTING_KEYS) {
                                    return@intercept profile.marketName
                                }
                                chain.proceed()
                            }
                    }
                }
            }
            module.log(Log.INFO, TAG, "QQ Pandora DeviceInfoMonitor hooked")
        }.onFailure {
            module.log(Log.WARN, TAG, "QQ Pandora hook failed: ${it.message}")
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
        if (!hookedLoaders.add(classLoader)) return

        runCatching {
            val cache = context?.let { DexMethodCache(module, it) }
            val cachedMethod = cache?.tryLoadCached(CACHE_KEY, classLoader)
            if (cachedMethod != null) {
                val cachedTablet = resolveTabletEnumConstant(cachedMethod)
                if (cachedTablet != null) {
                    cachedMethod.isAccessible = true
                    module.hookToReturn(cachedMethod, cachedTablet, protective = true)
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
                    module.log(Log.WARN, TAG, "QQ tablet enum getter not found (anchors=${anchorCandidates.size})")
                    return
                }

                val strictMatches = resolvedPairs.filter { (data, _, _) ->
                    matchesStrictQqDeviceRule(data)
                }

                val winner = when {
                    strictMatches.size == 1 -> strictMatches.single()
                    strictMatches.size > 1 -> {
                        module.log(Log.WARN, TAG, "QQ ambiguous strict candidates=${strictMatches.size}, aborting")
                        return
                    }
                    resolvedPairs.size == 1 -> resolvedPairs.single()
                    else -> {
                        val padUtilNarrowed = resolvedPairs.filter { (_, method, _) ->
                            method.declaringClass.name == PAD_UTIL_CLASS ||
                                method.declaringClass.name == LEGACY_PAD_UTIL_CLASS
                        }
                        if (padUtilNarrowed.size == 1) {
                            padUtilNarrowed.single()
                        } else {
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
                method.isAccessible = true
                module.hookToReturn(method, tabletEnum, protective = true)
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
