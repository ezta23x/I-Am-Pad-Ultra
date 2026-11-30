package io.github.ezta23x.impadultra.hook

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicBoolean

class QqHookerTest {

    enum class DeviceType { PHONE, TABLET, FOLD }
    enum class OtherEnum { PHONE, PAD }

    object Fixtures {
        @JvmStatic
        fun validTabletGetter(context: Context): DeviceType = DeviceType.PHONE

        @JvmStatic
        fun missingTabletConstant(context: Context): OtherEnum = OtherEnum.PHONE

        @JvmStatic
        fun nonEnumGetter(context: Context): String = "TABLET"

        @JvmStatic
        fun wrongParamCount(): DeviceType = DeviceType.PHONE

        fun instanceMethod(context: Context): DeviceType = DeviceType.PHONE
    }

    object MockPadUtilSingle {
        private val initialized = AtomicBoolean(false)
        private var cachedDeviceType: DeviceType = DeviceType.PHONE

        @JvmStatic
        fun getDeviceType(context: Context): DeviceType = cachedDeviceType

        @JvmStatic
        fun isFoldSwitchOpen(context: Context): Boolean = false

        fun readState(): Pair<Boolean, DeviceType> = initialized.get() to cachedDeviceType

        fun reset() {
            initialized.set(false)
            cachedDeviceType = DeviceType.PHONE
        }
    }

    object MockPadUtilAmbiguous {
        @JvmStatic
        fun firstGetter(context: Context): DeviceType = DeviceType.PHONE

        @JvmStatic
        fun secondGetter(context: Context): DeviceType = DeviceType.PHONE
    }

    @Test
    fun resolveTabletEnumConstant_returnsTabletForMatchingStaticGetter() {
        val method = Fixtures::class.java.getDeclaredMethod("validTabletGetter", Context::class.java)
        assertEquals(DeviceType.TABLET, QqHooker.resolveTabletEnumConstant(method))
    }

    @Test
    fun resolveTabletEnumConstant_rejectsMissingTabletEnum() {
        val method = Fixtures::class.java.getDeclaredMethod("missingTabletConstant", Context::class.java)
        assertNull(QqHooker.resolveTabletEnumConstant(method))
    }

    @Test
    fun resolveTabletEnumConstant_rejectsNonEnumAndWrongSignatures() {
        val nonEnum = Fixtures::class.java.getDeclaredMethod("nonEnumGetter", Context::class.java)
        val noParams = Fixtures::class.java.getDeclaredMethod("wrongParamCount")
        val instance = Fixtures::class.java.getDeclaredMethod("instanceMethod", Context::class.java)

        assertNull(QqHooker.resolveTabletEnumConstant(nonEnum))
        assertNull(QqHooker.resolveTabletEnumConstant(noParams))
        assertNull(QqHooker.resolveTabletEnumConstant(instance))
    }

    @Test
    fun resolveUniqueTabletGetter_handlesSingleAndAmbiguousGetters() {
        val match = QqHooker.resolveUniqueTabletGetter(MockPadUtilSingle::class.java)
        assertNotNull(match)
        assertEquals("getDeviceType", match!!.first.name)
        assertEquals(DeviceType.TABLET, match.second)

        assertNull(QqHooker.resolveUniqueTabletGetter(MockPadUtilAmbiguous::class.java))
    }

    @Test
    fun syncPadUtilCachedFields_updatesDeviceTypeAndInitializedFlag() {
        MockPadUtilSingle.reset()
        try {
            QqHooker.syncPadUtilCachedFields(
                MockPadUtilSingle::class.java,
                DeviceType::class.java,
                DeviceType.TABLET,
            )
            val (flag, deviceType) = MockPadUtilSingle.readState()
            assertTrue(flag)
            assertEquals(DeviceType.TABLET, deviceType)
        } finally {
            MockPadUtilSingle.reset()
        }
    }
}
