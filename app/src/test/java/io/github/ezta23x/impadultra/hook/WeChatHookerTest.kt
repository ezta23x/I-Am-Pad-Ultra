package io.github.ezta23x.impadultra.hook

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WeChatHookerTest {

    private val workerProfile = "com.tencent.mm.app.s7"

    @Test
    fun supportedWeChatProcess_allowsMainAndPushAndSkipsOtherSubprocesses() {
        assertTrue(WeChatHooker.isSupportedWeChatProcess("com.tencent.mm"))
        assertTrue(WeChatHooker.isSupportedWeChatProcess("com.tencent.mm:push"))
        assertTrue(WeChatHooker.isSupportedWeChatProcess(null))
        assertTrue(WeChatHooker.isSupportedWeChatProcess(""))

        assertFalse(WeChatHooker.isSupportedWeChatProcess("com.tencent.mm:appbrand0"))
        assertFalse(WeChatHooker.isSupportedWeChatProcess("com.tencent.mm:tools"))
        assertFalse(WeChatHooker.isSupportedWeChatProcess("com.tencent.mm:toolsmp"))
        assertFalse(WeChatHooker.isSupportedWeChatProcess("com.tencent.mm:sandbox"))

        assertTrue(WeChatHooker.isPushProcess("com.tencent.mm:push"))
        assertFalse(WeChatHooker.isPushProcess("com.tencent.mm"))
        assertFalse(WeChatHooker.isPushProcess(null))
    }

    @Test
    fun spoofEnabled_forPadAuthCallersAndFallbackOnly() {
        val workerProfile = "com.tencent.mm.app.s7"
        val loginUtil = "com.tencent.mm.plugin.account.ui.n6"
        val manualAuth = "com.tencent.mm.plugin.account.ui.d1"

        val workerStack = sequenceOf(
            "io.github.ezta23x.impadultra.hook.WeChatHooker\$hook\$1",
            "io.github.ezta23x.impadultra.zygisk.ArtHookBridgeRuntime",
            "java.lang.reflect.Method",
            "io.github.ezta23x.impadultra.zygisk.WkBr1",
            "com.tencent.mm.ui.ok",
            workerProfile,
            "com.tencent.mm.app.MMApplicationLike",
        )
        assertTrue(
            WeChatHooker.shouldSpoofFoldableForStack(
                workerStack,
                workerProfile,
                loginUtil,
                "com.tencent.mm.ui.ok",
                manualAuth,
            ),
        )

        val loginLaunchedFromLauncher = sequenceOf(
            "com.tencent.mm.ui.ok",
            "com.tencent.mm.plugin.account.ui.LoginUI",
            "com.tencent.mm.ui.LauncherUI",
        )
        assertTrue(
            WeChatHooker.shouldSpoofFoldableForStack(
                loginLaunchedFromLauncher,
                workerProfile,
                loginUtil,
                "com.tencent.mm.ui.ok",
                manualAuth,
            ),
        )

        val fallbackWhenAnchorMissing = sequenceOf(
            "com.tencent.mm.ui.ok",
            "com.tencent.mm.ui.LauncherUI",
        )
        assertTrue(
            WeChatHooker.shouldSpoofFoldableForStack(
                fallbackWhenAnchorMissing,
                null,
                loginUtil,
                "com.tencent.mm.ui.ok",
                manualAuth,
            ),
        )

        val nonAuthLauncherStack = sequenceOf(
            "com.tencent.mm.ui.ok",
            "gg5.f",
            "com.tencent.mm.ui.LauncherUI",
            "android.app.ActivityThread",
        )
        assertFalse(
            WeChatHooker.shouldSpoofFoldableForStack(
                nonAuthLauncherStack,
                workerProfile,
                loginUtil,
                "com.tencent.mm.ui.ok",
                manualAuth,
            ),
        )

        val finderStack = sequenceOf(
            "com.tencent.mm.ui.ok",
            "com.tencent.mm.plugin.finder.feed.ui.FinderHomeUI",
        )
        assertFalse(
            WeChatHooker.shouldSpoofFoldableForStack(
                finderStack,
                workerProfile,
                loginUtil,
                "com.tencent.mm.ui.ok",
                manualAuth,
            ),
        )
    }

    @Test
    fun spoofStackArrayOverload_matchesAllowlistAndIgnoresWrapperFrames() {
        val workerProfile = "com.tencent.mm.app.s7"
        val loginUtil = "com.tencent.mm.plugin.account.ui.n6"
        val manualAuth = "pd1.g"
        val frame = { cls: String -> StackTraceElement(cls, "run", "$cls.java", 1) }

        val workerFrames = arrayOf(
            frame("io.github.ezta23x.impadultra.zygisk.ArtHookBridgeRuntime"),
            frame("com.tencent.mm.ui.ok"),
            frame(workerProfile),
            frame("com.tencent.mm.app.MMApplicationLike"),
        )
        assertTrue(
            WeChatHooker.shouldSpoofFoldableForStack(
                frames = workerFrames,
                workerProfileClass = workerProfile,
                loginUtilClass = loginUtil,
                hookedUiClass = "com.tencent.mm.ui.ok",
                manualAuthClass = manualAuth,
            ),
        )

        val manualAuthFrames = arrayOf(
            frame("com.tencent.mm.ui.ok"),
            frame(manualAuth),
            frame("com.tencent.mm.modelbase.s1"),
        )
        assertTrue(
            WeChatHooker.shouldSpoofFoldableForStack(
                frames = manualAuthFrames,
                workerProfileClass = workerProfile,
                loginUtilClass = loginUtil,
                hookedUiClass = "com.tencent.mm.ui.ok",
                manualAuthClass = manualAuth,
            ),
        )

        val uiFrames = arrayOf(
            frame("com.tencent.mm.ui.ok"),
            frame("com.tencent.mm.ui.LauncherUI"),
            frame("android.app.ActivityThread"),
        )
        assertFalse(
            WeChatHooker.shouldSpoofFoldableForStack(
                frames = uiFrames,
                workerProfileClass = workerProfile,
                loginUtilClass = loginUtil,
                hookedUiClass = "com.tencent.mm.ui.ok",
                manualAuthClass = manualAuth,
            ),
        )
    }

    @Test
    fun hookInstallGate_retriesAfterFailureAndLocksAfterSuccess() {
        val gate = WeChatHooker.HookInstallGate()
        var attempts = 0

        assertFalse(gate.tryInstall {
            attempts++
            false
        })
        assertFalse(gate.isInstalled)

        assertFalse(gate.tryInstall {
            attempts++
            false
        })
        assertFalse(gate.isInstalled)

        assertTrue(gate.tryInstall {
            attempts++
            true
        })
        assertTrue(gate.isInstalled)

        assertTrue(gate.tryInstall {
            attempts++
            false
        })
        assertTrue(gate.isInstalled)
        assertTrue(attempts == 3)
    }

    @Test
    fun findMethodInHierarchy_findsInheritedMethodSkipsStaticAndChecksAuxProcesses() {
        val inherited = io.github.ezta23x.impadultra.core.findMethodInHierarchy(
            SubFixture::class.java,
            "onBaseContextAttached",
            arrayOf(String::class.java),
        )
        assertTrue(inherited != null && inherited.declaringClass == BaseFixture::class.java)
        assertTrue(
            io.github.ezta23x.impadultra.core.findMethodInHierarchy(
                SubFixture::class.java,
                "onBaseContextAttached",
                emptyArray(),
            ) == null,
        )
        assertTrue(
            io.github.ezta23x.impadultra.core.findMethodInHierarchy(
                SubFixture::class.java,
                "staticHelper",
            ) == null,
        )
        assertTrue(
            io.github.ezta23x.impadultra.core.findMethodInHierarchy(
                SubFixture::class.java,
                "staticHelper",
                emptyArray(),
                allowStatic = true,
            ) != null,
        )
        assertTrue(
            io.github.ezta23x.impadultra.core.findMethodInHierarchy(
                SubFixture::class.java,
                "createDelegate",
            ) == null,
        )

        assertTrue(io.github.ezta23x.impadultra.core.isIgnoredAuxProcess("com.alibaba.android.rimet:gpu_process"))
        assertTrue(io.github.ezta23x.impadultra.core.isIgnoredAuxProcess("com.alibaba.android.rimet:dex2oat"))
        assertTrue(io.github.ezta23x.impadultra.core.isIgnoredAuxProcess("com.alibaba.android.rimet:sandboxed_process0"))
        assertTrue(io.github.ezta23x.impadultra.core.isIgnoredAuxProcess("com.alibaba.android.rimet:normal_render_proc0"))
        assertFalse(io.github.ezta23x.impadultra.core.isIgnoredAuxProcess("com.alibaba.android.rimet"))
        assertFalse(io.github.ezta23x.impadultra.core.isIgnoredAuxProcess("com.alibaba.android.rimet:push"))
        assertFalse(io.github.ezta23x.impadultra.core.isIgnoredAuxProcess("com.alibaba.android.rimet:channel"))
    }

    private open class BaseFixture {
        companion object {
            @JvmStatic
            @Suppress("unused")
            fun staticHelper() = Unit
        }

        @Suppress("unused")
        open fun onBaseContextAttached(tag: String) = Unit
    }

    private class SubFixture : BaseFixture()
}
