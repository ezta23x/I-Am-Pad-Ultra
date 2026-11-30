package io.github.ezta23x.impadultra.core

import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceSpooferTest {

    @Test
    fun defaultTabletModel_matchesXiaomiPad8() {
        assertEquals("25097RP43C", DeviceSpoofer.DEFAULT_TABLET_MODEL)
    }
}
