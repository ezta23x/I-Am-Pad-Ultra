package io.github.ezta23x.impadultra.core

import android.os.Build
import android.provider.Settings
import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.extension.toClass
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import java.util.concurrent.atomic.AtomicBoolean

internal object DeviceSpoofer {

    // Xiaomi Pad 8 (China)
    const val DEFAULT_TABLET_MODEL = "25097RP43C"
    private const val PROP_CHARACTERISTICS = "ro.build.characteristics"
    private const val PROP_MULTI_DISPLAY = "persist.sys.muiltdisplay_type"

    val DEVICE_NAME_SETTING_KEYS: Set<String> = setOf(
        "device_name",
        "bluetooth_name",
        "miui_device_name",
    )

    data class TabletProfile(
        val brand: String,
        val manufacturer: String,
        val model: String,
        val device: String,
        val product: String,
        val board: String,
        val marketName: String,
        val characteristics: String = "tablet",
    ) {
        fun resolveFingerprint(
            release: String? = Build.VERSION.RELEASE,
            buildId: String? = Build.ID,
            incremental: String? = Build.VERSION.INCREMENTAL,
        ): String {
            val rel = release?.takeIf { it.isNotBlank() } ?: "15"
            val id = buildId?.takeIf { it.isNotBlank() } ?: "AP3A.240905.015.A2"
            val prefix = "$brand/$product/$device:$rel/$id/"
            val suffix = ":user/release-keys"
            val maxIncLen = (90 - prefix.length - suffix.length).coerceAtLeast(1)
            val rawInc = incremental?.takeIf { it.isNotBlank() } ?: "OS3.0.12.0.WPZCNXM"
            val safeInc = if (rawInc.length > maxIncLen) rawInc.substring(0, maxIncLen) else rawInc
            return "$prefix$safeInc$suffix"
        }

        fun buildPropertyOverrides(
            fingerprint: String = resolveFingerprint(),
        ): Map<String, String> = linkedMapOf(
            "ro.product.model" to model,
            "ro.product.system.model" to model,
            "ro.product.vendor.model" to model,
            "ro.product.odm.model" to model,
            "ro.product.product.model" to model,
            "ro.product.system_ext.model" to model,
            "ro.product.marketname" to marketName,
            "ro.product.vendor.marketname" to marketName,
            "ro.product.brand" to brand,
            "ro.product.system.brand" to brand,
            "ro.product.vendor.brand" to brand,
            "ro.product.odm.brand" to brand,
            "ro.product.product.brand" to brand,
            "ro.build.brand" to brand,
            "ro.product.manufacturer" to manufacturer,
            "ro.product.system.manufacturer" to manufacturer,
            "ro.product.vendor.manufacturer" to manufacturer,
            "ro.product.odm.manufacturer" to manufacturer,
            "ro.product.product.manufacturer" to manufacturer,
            "ro.product.device" to device,
            "ro.product.system.device" to device,
            "ro.product.vendor.device" to device,
            "ro.product.odm.device" to device,
            "ro.product.product.device" to device,
            "ro.build.product" to product,
            "ro.product.name" to product,
            "ro.product.system.name" to product,
            "ro.product.vendor.name" to product,
            "ro.product.odm.name" to product,
            "ro.product.product.name" to product,
            "ro.product.board" to board,
            PROP_CHARACTERISTICS to characteristics,
            PROP_MULTI_DISPLAY to "0",
            "ro.build.fingerprint" to fingerprint,
            "ro.system.build.fingerprint" to fingerprint,
            "ro.vendor.build.fingerprint" to fingerprint,
            "ro.odm.build.fingerprint" to fingerprint,
            "ro.product.build.fingerprint" to fingerprint,
            "ro.bootimage.build.fingerprint" to fingerprint,
        )

        companion object {
            val XIAOMI_PAD_8 = TabletProfile(
                brand = "Xiaomi",
                manufacturer = "Xiaomi",
                model = DEFAULT_TABLET_MODEL,
                device = "yupei",
                product = "yupei",
                board = "yupei",
                marketName = "Xiaomi Pad 8",
            )
        }
    }

    private val basicPropertiesHooked = AtomicBoolean(false)
    private val fullProfileHooked = AtomicBoolean(false)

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
                val pad8 = TabletProfile.XIAOMI_PAD_8
                runCatching { firstField { name("DEVICE") }.set(pad8.device) }
                runCatching { firstField { name("PRODUCT") }.set(pad8.product) }
                runCatching { firstField { name("BOARD") }.set(pad8.board) }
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

    fun installFullProfile(
        module: XposedModule,
        profile: TabletProfile = TabletProfile.XIAOMI_PAD_8,
    ) {
        val fingerprint = profile.resolveFingerprint()
        Build::class.resolve().run {
            runCatching { firstField { name("MANUFACTURER") }.set(profile.manufacturer) }
            runCatching { firstField { name("BRAND") }.set(profile.brand) }
            runCatching { firstField { name("MODEL") }.set(profile.model) }
            runCatching { firstField { name("DEVICE") }.set(profile.device) }
            runCatching { firstField { name("PRODUCT") }.set(profile.product) }
            runCatching { firstField { name("BOARD") }.set(profile.board) }
            runCatching { firstField { name("FINGERPRINT") }.set(fingerprint) }
        }

        if (!fullProfileHooked.compareAndSet(false, true)) return
        val overrides = profile.buildPropertyOverrides(fingerprint)

        runCatching {
            Build::class.java.declaredMethods
                .filter { it.name == "getString" && it.returnType == String::class.java }
                .forEach { method ->
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val key = chain.args.firstOrNull() as? String
                            val override = key?.let(overrides::get)
                            override ?: chain.proceed()
                        }
                }
        }

        runCatching {
            val sysProps = "android.os.SystemProperties".toClass().resolve()
            sysProps.method {
                name("get")
                returnType(String::class)
            }.forEach { method ->
                module.hook(method.self)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val key = chain.args.firstOrNull() as? String
                        val override = key?.let(overrides::get)
                        override ?: chain.proceed()
                    }
            }
            sysProps.method {
                name("getInt")
            }.forEach { method ->
                module.hook(method.self)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (chain.args.firstOrNull() == PROP_MULTI_DISPLAY) {
                            return@intercept 0
                        }
                        chain.proceed()
                    }
            }
        }

        hookDeviceNameSettings(module, Settings.Global::class.java, profile.marketName)
        hookDeviceNameSettings(module, Settings.System::class.java, profile.marketName)
    }

    private fun hookDeviceNameSettings(
        module: XposedModule,
        settingsClass: Class<*>,
        marketName: String,
    ) {
        runCatching {
            settingsClass.declaredMethods
                .filter {
                    it.name == "getString" &&
                        it.parameterTypes.size >= 2 &&
                        it.parameterTypes[1] == String::class.java
                }
                .forEach { method ->
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val key = chain.args.getOrNull(1) as? String
                            if (key != null && key in DEVICE_NAME_SETTING_KEYS) {
                                return@intercept marketName
                            }
                            chain.proceed()
                        }
                }
        }
    }
}
