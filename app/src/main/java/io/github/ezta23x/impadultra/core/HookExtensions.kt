package io.github.ezta23x.impadultra.core

import android.app.Application
import android.app.Instrumentation
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import com.highcapable.kavaref.extension.toClassOrNull
import io.github.ezta23x.impadultra.BuildConfig
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.wrap.DexMethod
import java.lang.reflect.Method
import java.util.concurrent.atomic.AtomicBoolean

internal fun findMethodInHierarchy(
    clazz: Class<*>?,
    name: String,
    vararg paramTypes: Class<*>,
): Method? {
    var current: Class<*>? = clazz
    while (current != null && current != Any::class.java) {
        val match = runCatching {
            current.declaredMethods.firstOrNull { method ->
                method.name == name &&
                    (paramTypes.isEmpty() || method.parameterTypes.contentEquals(paramTypes))
            }
        }.getOrNull()
        if (match != null) {
            match.isAccessible = true
            return match
        }
        current = current.superclass
    }
    return null
}

internal fun XposedModule.afterApplicationAttach(
    hostClassLoader: ClassLoader,
    tag: String = BuildConfig.APPLICATION_ID,
    action: (Context) -> Unit,
) {
    val tinkerApplicationClass = "com.tencent.tinker.loader.app.TinkerApplication".toClassOrNull(hostClassLoader)
    val tinkerMethod = findMethodInHierarchy(tinkerApplicationClass, "onBaseContextAttached")
    val invoked = AtomicBoolean(false)
    val actionWrapper: (Context) -> Unit = { context ->
        if (invoked.compareAndSet(false, true)) {
            runCatching { action(context) }.onFailure {
                log(Log.ERROR, tag, "Failed to execute afterApplicationAttach hook: ${it.message}")
            }
        }
    }

    if (tinkerMethod != null) {
        hook(tinkerMethod)
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept { chain ->
                val result = chain.proceed()
                val context = (chain.thisObject as? Context)?.takeIf { it.classLoader != null }
                    ?: (chain.args.firstOrNull() as? Context)
                context?.let(actionWrapper)
                result
            }
    } else {
        runCatching {
            val attachBaseContext = ContextWrapper::class.java.getDeclaredMethod(
                "attachBaseContext",
                Context::class.java,
            ).apply { isAccessible = true }
            hook(attachBaseContext)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val result = chain.proceed()
                    if (chain.thisObject is Application) {
                        (chain.thisObject as? Context)?.let(actionWrapper)
                    }
                    result
                }
        }.onFailure {
            log(Log.WARN, tag, "ContextWrapper.attachBaseContext hook failed: ${it.message}")
        }
    }

    runCatching {
        val callApplicationOnCreate = Instrumentation::class.java.getDeclaredMethod(
            "callApplicationOnCreate",
            Application::class.java,
        ).apply { isAccessible = true }
        hook(callApplicationOnCreate)
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept { chain ->
                (chain.args.firstOrNull() as? Application)?.let(actionWrapper)
                chain.proceed()
            }
    }.onFailure {
        log(Log.WARN, tag, "Instrumentation.callApplicationOnCreate hook failed: ${it.message}")
    }
}

internal fun XposedModule.hookToReturn(
    method: Method,
    value: Any?,
    protective: Boolean = false,
): XposedInterface.HookHandle {
    val builder = hook(method)
    if (protective) {
        builder.setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
    }
    return builder.intercept { value }
}

internal fun XposedModule.hookAllToReturn(
    methods: Iterable<Method>,
    value: Any?,
    protective: Boolean = false,
) {
    methods.forEach { hookToReturn(it, value, protective) }
}

internal fun XposedModule.hookDexMethodToReturn(
    cache: DexMethodCache,
    cacheKey: String,
    classLoader: ClassLoader,
    value: Any?,
    protective: Boolean = false,
    finder: DexKitBridge.() -> DexMethod,
) {
    val method = cache.findOrLoad(cacheKey, classLoader, finder)
    hookToReturn(method, value, protective)
}
