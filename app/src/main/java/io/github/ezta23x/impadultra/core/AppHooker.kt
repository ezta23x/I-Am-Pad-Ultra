package io.github.ezta23x.impadultra.core

import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface

/**
 * Contract for a target host application adapter.
 */
internal interface AppHooker {
    val name: String

    fun matchesPackage(packageName: String): Boolean = false

    fun matchesClassLoader(classLoader: ClassLoader?): Boolean = false

    fun matches(param: XposedModuleInterface.PackageReadyParam): Boolean =
        matchesPackage(param.packageName) || matchesClassLoader(param.classLoader)

    fun hook(
        module: XposedModule,
        param: XposedModuleInterface.PackageReadyParam,
        processName: String?,
    )
}

internal fun ClassLoader?.hasAnyClass(vararg classNames: String): Boolean {
    val loader = this ?: return false
    return classNames.any { name ->
        runCatching { Class.forName(name, false, loader) }.isSuccess
    }
}
