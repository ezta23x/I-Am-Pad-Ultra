package io.github.ezta23x.impadultra.core

import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface

/**
 * Contract for a target host application adapter.
 */
internal interface AppHooker {
    val name: String

    fun matches(param: XposedModuleInterface.PackageReadyParam): Boolean

    fun hook(
        module: XposedModule,
        param: XposedModuleInterface.PackageReadyParam,
        processName: String?,
    )
}
