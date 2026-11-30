package io.github.ezta23x.impadultra.core

import android.os.Build
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.toClass
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import java.util.concurrent.atomic.AtomicBoolean

internal object DeviceSpoofer {

    // Xiaomi Pad 8 (China)
    const val DEFAULT_TABLET_MODEL = "25097RP43C"
    private const val DEFAULT_TABLET_DEVICE = "yupei"
    private const val PROP_CHARACTERISTICS = "ro.build.characteristics"

    private val basicPropertiesHooked = AtomicBoolean(false)

    fun simulateTabletModel(
        brand: String,
        model: String,
        manufacturer: String = brand,
    ) {
        Build::class.resolve().run {
            runCatching { firstField { name("MANUFACTURER") }.set(manufacturer) }
            runCatching { firstField { name("BRAND") }.set(brand) }
            runCatching { firstField { name("MODEL") }.set(model) }
            if (model == DEFAULT_TABLET_MODEL) {
                runCatching { firstField { name("DEVICE") }.set(DEFAULT_TABLET_DEVICE) }
                runCatching { firstField { name("PRODUCT") }.set(DEFAULT_TABLET_DEVICE) }
                runCatching { firstField { name("BOARD") }.set(DEFAULT_TABLET_DEVICE) }
            }
        }
    }

    fun simulateTabletProperties(module: XposedModule) {
        if (!basicPropertiesHooked.compareAndSet(false, true)) return
        "android.os.SystemProperties".toClass().resolve().method {
            name("get")
            returnType(String::class)
        }.forEach { method ->
            module.hook(method.self)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (chain.args.firstOrNull() == PROP_CHARACTERISTICS) {
                        return@intercept "tablet"
                    }
                    return@intercept chain.proceed()
                }
        }
    }
}
