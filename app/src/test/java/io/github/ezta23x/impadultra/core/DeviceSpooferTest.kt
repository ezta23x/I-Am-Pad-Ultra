package io.github.ezta23x.impadultra.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceSpooferTest {

    @Test
    fun xiaomiPad8Profile_buildsCoherentAndBoundedProperties() {
        val profile = DeviceSpoofer.TabletProfile.XIAOMI_PAD_8
        val fingerprint = profile.resolveFingerprint(
            release = "15",
            buildId = "AP3A.240905.015.A2",
            incremental = "OS3.0.12.0.WPZCNXM",
        )
        assertTrue(fingerprint.startsWith("Xiaomi/yupei/yupei:"))
        assertTrue(fingerprint.length <= 90)

        val overrides = profile.buildPropertyOverrides(fingerprint)
        assertEquals("25097RP43C", overrides["ro.product.model"])
        assertEquals("yupei", overrides["ro.product.device"])
        assertEquals("yupei", overrides["ro.product.name"])
        assertEquals("yupei", overrides["ro.product.board"])
        assertEquals("Xiaomi", overrides["ro.product.brand"])
        assertEquals("Xiaomi", overrides["ro.product.manufacturer"])
        assertEquals("Xiaomi Pad 8", overrides["ro.product.marketname"])
        assertEquals("tablet", overrides["ro.build.characteristics"])
        assertEquals("0", overrides["persist.sys.muiltdisplay_type"])
        assertEquals(fingerprint, overrides["ro.build.fingerprint"])
        assertEquals(fingerprint, overrides["ro.vendor.build.fingerprint"])
    }

    @Test
    fun resolveFingerprint_truncatesLongIncrementalWithinBionicPropLimit() {
        val profile = DeviceSpoofer.TabletProfile.XIAOMI_PAD_8
        val longIncremental = "V".repeat(120)
        val fingerprint = profile.resolveFingerprint(
            release = "16",
            buildId = "BP2A.250605.031.A2",
            incremental = longIncremental,
        )
        assertTrue(fingerprint.length <= 90)
        assertTrue(fingerprint.startsWith("Xiaomi/yupei/yupei:16/BP2A.250605.031.A2/"))
        assertTrue(fingerprint.endsWith(":user/release-keys"))
    }
}
