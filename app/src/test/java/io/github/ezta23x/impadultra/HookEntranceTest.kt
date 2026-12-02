package io.github.ezta23x.impadultra

import io.github.ezta23x.impadultra.hook.CustomWeWorkHooker
import io.github.ezta23x.impadultra.hook.QqHooker
import io.github.ezta23x.impadultra.hook.WeWorkHooker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HookEntranceTest {

    @Test
    fun weWorkHooker_isRegisteredBeforeCustomWeWorkHooker() {
        val entrance = HookEntrance()
        val weWorkIdx = entrance.hookers.indexOfFirst { it is WeWorkHooker }
        val customIdx = entrance.hookers.indexOfFirst { it is CustomWeWorkHooker }
        assertTrue("WeWorkHooker must exist", weWorkIdx >= 0)
        assertTrue("CustomWeWorkHooker must exist", customIdx >= 0)
        assertTrue("WeWorkHooker must precede CustomWeWorkHooker", weWorkIdx < customIdx)
    }

    @Test
    fun hookers_consolidatesQqAndTimIntoSingleQqHooker() {
        val entrance = HookEntrance()
        assertEquals(7, entrance.hookers.size)
        assertEquals(1, entrance.hookers.count { it is QqHooker })
    }
}
