package io.github.ezta23x.impadultra.hook

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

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
}
