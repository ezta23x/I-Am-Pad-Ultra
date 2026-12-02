package io.github.ezta23x.impadultra.hook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QqHookerTest {

    @Test
    fun resolveStringPropertyOverride_handlesAllSupportedDeviceProps() {
        assertEquals(
            "tablet",
            QqHooker.resolveStringPropertyOverride("ro.build.characteristics"),
        )
        assertEquals(
            "tablet",
            QqHooker.resolveStringPropertyOverride("ro.vivo.device.type"),
        )
        assertEquals(
            "PAD",
            QqHooker.resolveStringPropertyOverride("ro.config.zui.devicetype"),
        )
        assertNull(QqHooker.resolveStringPropertyOverride("ro.product.model"))
        assertNull(QqHooker.resolveStringPropertyOverride("persist.sys.muiltdisplay_type"))
        assertNull(QqHooker.resolveStringPropertyOverride(null))
    }

    @Test
    fun resolveIntPropertyOverride_targetsOnlyMuiltdisplayType() {
        assertEquals(
            0,
            QqHooker.resolveIntPropertyOverride("persist.sys.muiltdisplay_type"),
        )
        assertNull(QqHooker.resolveIntPropertyOverride("ro.build.characteristics"))
        assertNull(QqHooker.resolveIntPropertyOverride("ro.build.version.sdk"))
        assertNull(QqHooker.resolveIntPropertyOverride(null))
    }

    @Test
    fun resolveOplusFeatureOverride_enablesTabletAndDisablesFold() {
        assertTrue(QqHooker.resolveOplusFeatureOverride("oplus.hardware.type.tablet") == true)
        assertFalse(QqHooker.resolveOplusFeatureOverride("oplus.hardware.type.fold") == true)
        assertNull(QqHooker.resolveOplusFeatureOverride("oplus.hardware.nfc"))
        assertNull(QqHooker.resolveOplusFeatureOverride(null))
    }

    @Test
    fun isTargetPackage_matchesQqAndTimOnly() {
        assertTrue(QqHooker.isTargetPackage("com.tencent.mobileqq"))
        assertTrue(QqHooker.isTargetPackage("com.tencent.tim"))
        assertFalse(QqHooker.isTargetPackage("com.tencent.mm"))
        assertFalse(QqHooker.isTargetPackage("com.tencent.wework"))
        assertFalse(QqHooker.isTargetPackage("com.example.tim"))
        assertFalse(QqHooker.isTargetPackage(null))
    }
}
