package io.github.ezta23x.impadultra.hook

import android.content.Context
import android.util.Log
import com.highcapable.kavaref.extension.toClassOrNull
import io.github.ezta23x.impadultra.BuildConfig
import io.github.ezta23x.impadultra.core.AppHooker
import io.github.ezta23x.impadultra.core.DexKitLoader
import io.github.ezta23x.impadultra.core.DexMethodCache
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
 * QQ adapter aligned with NKU100/ImPad (v1.1.3):
 * 1. Scoped strictly to `<packageName>:MSF` with zero Build/SystemProperties spoofing.
 * 2. Bridges `QFixApplicationImplProxy.attachBaseContext(Context)` to obtain the real runtime ClassLoader.
 * 3. Caches and hooks the unique static `Context -> Enum(TABLET)` getter anchored by `"PadUtil"` and `"context is null"`.
 */
internal class QqHooker : AppHooker {

    override val name: String = "QQ"

    companion object {
        private const val TAG = "${BuildConfig.APPLICATION_ID}.QQ"
        private const val CACHE_KEY = "m_q1"
        private const val QFIX_PROXY_CLASS = "com.tencent.common.app.QFixApplicationImplProxy"
        private const val PAD_UTIL_CLASS = "com.tencent.common.config.PadUtil"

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

    override fun matches(param: XposedModuleInterface.PackageReadyParam): Boolean =
        param.packageName.contains("com.tencent.mobileqq")

    override fun hook(
        module: XposedModule,
        param: XposedModuleInterface.PackageReadyParam,
        processName: String?,
    ) {
        if (processName != "${param.packageName}:MSF") {
            return
        }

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
                            installTabletEnumHook(module, context, realLoader)
                        } else {
                            module.log(Log.WARN, TAG, "QQ(:MSF) attachBaseContext completed without ClassLoader")
                        }
                    }
                    result
                }
            module.log(Log.INFO, TAG, "QQ(:MSF) QFix attachBaseContext hooked")
            return
        }

        module.log(Log.WARN, TAG, "QQ(:MSF) QFix proxy absent, falling back to afterApplicationAttach")
        module.afterApplicationAttach(param.classLoader, TAG) { context ->
            installTabletEnumHook(module, context, context.classLoader ?: param.classLoader)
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
                        "QQ(:MSF) cached hook ${cachedMethod.declaringClass.name}.${cachedMethod.name} -> TABLET",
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
                    module.log(Log.WARN, TAG, "QQ(:MSF) tablet enum getter not found (anchors=${anchorCandidates.size})")
                    return
                }

                val strictMatches = resolvedPairs.filter { (data, _, _) ->
                    matchesStrictQqDeviceRule(data)
                }

                val winner = when {
                    strictMatches.size == 1 -> strictMatches.single()
                    strictMatches.size > 1 -> {
                        module.log(Log.WARN, TAG, "QQ(:MSF) ambiguous strict candidates=${strictMatches.size}, aborting")
                        return
                    }
                    resolvedPairs.size == 1 -> resolvedPairs.single()
                    else -> {
                        val padUtilNarrowed = resolvedPairs.filter { (_, method, _) ->
                            method.declaringClass.name == PAD_UTIL_CLASS
                        }
                        if (padUtilNarrowed.size == 1) {
                            padUtilNarrowed.single()
                        } else {
                            module.log(
                                Log.WARN,
                                TAG,
                                "QQ(:MSF) ambiguous fallback candidates=${resolvedPairs.size}, aborting",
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
                    "QQ(:MSF) hooked ${method.declaringClass.name}.${method.name} -> TABLET " +
                        "(strict=${strictMatches.size == 1})",
                )
            }
        }.onFailure {
            hookedLoaders.remove(classLoader)
            module.log(Log.ERROR, TAG, "QQ(:MSF) tablet enum hook failed: ${it.stackTraceToString()}")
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
