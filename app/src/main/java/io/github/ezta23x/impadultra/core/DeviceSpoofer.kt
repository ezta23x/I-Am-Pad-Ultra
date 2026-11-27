package io.github.ezta23x.impadultra.core

import android.os.Build
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.toClass
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule

internal object DeviceSpoofer {

    const val DEFAULT_TABLET_MODEL = "23046RP50C"

    fun simulateTabletModel(
        brand: String,
        model: String,
        manufacturer: String = brand,
    ) {
        Build::class.resolve().run {
            firstField { name("MANUFACTURER") }.set(manufacturer)
            firstField { name("BRAND") }.set(brand)
            firstField { name("MODEL") }.set(model)
        }
    }

    fun simulateTabletProperties(module: XposedModule) {
        "android.os.SystemProperties".toClass().resolve().method {
            name("get")
            returnType(String::class)
        }.forEach { method ->
            module.hook(method.self)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (chain.args.firstOrNull() == "ro.build.characteristics") {
                        return@intercept "tablet"
                    }
                    return@intercept chain.proceed()
                }
        }
    }
}
