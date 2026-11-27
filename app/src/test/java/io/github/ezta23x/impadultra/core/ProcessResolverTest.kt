package io.github.ezta23x.impadultra.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProcessResolverTest {

    @Test
    fun parseCmdline_readsNullTerminatedProcessName() {
        val bytes = "com.tencent.mobileqq:MSF\u0000ignored\u0000".toByteArray(Charsets.UTF_8)
        assertEquals("com.tencent.mobileqq:MSF", ProcessResolver.parseCmdline(bytes))
    }

    @Test
    fun parseCmdline_handlesNoNullByteAndTrimsWhitespace() {
        val bytes = "  com.tencent.mm  ".toByteArray(Charsets.UTF_8)
        assertEquals("com.tencent.mm", ProcessResolver.parseCmdline(bytes))
    }

    @Test
    fun parseCmdline_returnsNullForEmptyOrLeadingNull() {
        assertNull(ProcessResolver.parseCmdline(null))
        assertNull(ProcessResolver.parseCmdline(ByteArray(0)))
        assertNull(ProcessResolver.parseCmdline(byteArrayOf(0, 65, 66)))
        assertNull(ProcessResolver.parseCmdline("   \u0000".toByteArray(Charsets.UTF_8)))
    }
}
