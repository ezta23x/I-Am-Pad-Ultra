package io.github.ezta23x.impadultra.core

import android.app.Application
import android.content.Context
import android.util.Log
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.toClassOrNull
import io.github.ezta23x.impadultra.BuildConfig
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.wrap.DexMethod
import java.lang.reflect.Method
import java.util.concurrent.atomic.AtomicBoolean

internal fun XposedModule.afterApplicationAttach(
    hostClassLoader: ClassLoader,
    tag: String = BuildConfig.APPLICATION_ID,
    action: (Context) -> Unit,
) {
    val tinkerApplicationClass = "com.tencent.tinker.loader.app.TinkerApplication".toClassOrNull(hostClassLoader)
    val tinkerMethod = tinkerApplicationClass?.resolve()
        ?.method { name("onBaseContextAttached") }
        ?.firstOrNull()
        ?.self
    val invoked = AtomicBoolean(false)
    val actionWrapper: (Context) -> Unit = { context ->
        if (invoked.compareAndSet(false, true)) {
            runCatching { action(context) }.onFailure {
                log(Log.ERROR, tag, "Failed to execute afterApplicationAttach hook: ${it.message}")
            }
        }
    }

    val useBaseContextAttached = tinkerMethod != null
    val method = tinkerMethod ?: Application::class.resolve().firstMethod { name("onCreate") }.self

    hook(method).intercept { chain ->
        if (useBaseContextAttached) {
            val result = chain.proceed()
            val context = (chain.thisObject as? Context)?.takeIf { it.classLoader != null }
                ?: (chain.args.firstOrNull() as? Context)
            context?.let(actionWrapper)
            return@intercept result
        }
        val context = chain.thisObject as? Context
        context?.let(actionWrapper)
        return@intercept chain.proceed()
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
