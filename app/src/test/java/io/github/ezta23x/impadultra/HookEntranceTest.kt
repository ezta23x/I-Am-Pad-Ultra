package io.github.ezta23x.impadultra

import io.github.ezta23x.impadultra.hook.CustomWeWorkHooker
import io.github.ezta23x.impadultra.hook.QqHooker
import io.github.ezta23x.impadultra.hook.WeChatHooker
import io.github.ezta23x.impadultra.hook.WeWorkHooker
import io.github.ezta23x.impadultra.hook.XhsHooker
import io.github.libxposed.api.XposedModuleInterface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class HookEntranceTest {

    private fun fakePackageParam(pkg: String): XposedModuleInterface.PackageReadyParam =
        Proxy.newProxyInstance(
            XposedModuleInterface.PackageReadyParam::class.java.classLoader,
            arrayOf(XposedModuleInterface.PackageReadyParam::class.java),
        ) { _, method, _ ->
            when (method.name) {
                "getPackageName" -> pkg
                "isFirstPackage" -> true
                else -> null
            }
        } as XposedModuleInterface.PackageReadyParam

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

    @Test
    fun packageMatchers_acceptExactAndClonePrefixes_rejectSubstrings() {
        val weChat = WeChatHooker()
        assertTrue(weChat.matches(fakePackageParam("com.tencent.mm")))
        assertTrue(weChat.matches(fakePackageParam("com.tencent.mm.clone")))
        assertFalse(weChat.matches(fakePackageParam("foo.com.tencent.mm")))
        assertFalse(weChat.matches(fakePackageParam("com.tencent.mm2")))

        val weWork = WeWorkHooker()
        assertTrue(weWork.matches(fakePackageParam("com.tencent.wework")))
        assertTrue(weWork.matches(fakePackageParam("com.tencent.wework.work")))
        assertFalse(weWork.matches(fakePackageParam("fake.com.tencent.wework")))
        assertFalse(weWork.matches(fakePackageParam("com.tencent.weworkpro")))

        val xhs = XhsHooker()
        assertTrue(xhs.matches(fakePackageParam("com.xingin.xhs")))
        assertTrue(xhs.matches(fakePackageParam("com.xingin.xhs.clone")))
        assertFalse(xhs.matches(fakePackageParam("other.com.xingin.xhs")))
        assertFalse(xhs.matches(fakePackageParam("com.xingin.xhsapp")))
    }
}
