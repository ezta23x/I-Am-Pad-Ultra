package io.github.ezta23x.impadultra.hook

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WeChatHookerTest {

    private val workerProfile = "com.tencent.mm.app.s7"
    private val loginUtil = "wc1.h0"
    private val manualAuth = "pd1.g"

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
    fun spoofEnabled_forWorkerProfileAndPadLoginStacks() {
        val workerStack = sequenceOf(
            "io.github.ezta23x.impadultra.hook.WeChatHooker\$hook\$1",
            "io.github.ezta23x.impadultra.zygisk.ArtHookBridgeRuntime",
            "java.lang.reflect.Method",
            "io.github.ezta23x.impadultra.zygisk.WkBr1",
            "com.tencent.mm.ui.vk",
            "com.tencent.mm.app.s7",
            "com.tencent.mm.app.MMApplicationLike",
        )
        assertTrue(WeChatHooker.shouldSpoofFoldableForStack(workerStack, workerProfile, loginUtil))

        val loginUtilStack = sequenceOf(
            "LSPHooker_abc123",
            "com.tencent.mm.ui.ok",
            "wc1.h0",
            "com.tencent.mm.plugin.account.ui.LoginUI",
        )
        assertTrue(WeChatHooker.shouldSpoofFoldableForStack(loginUtilStack, workerProfile, loginUtil))

        val exDeviceStack = sequenceOf(
            "com.tencent.mm.ui.vk",
            "com.tencent.mm.plugin.login_exdevice.ui.LoginAsExDeviceUI",
        )
        assertTrue(WeChatHooker.shouldSpoofFoldableForStack(exDeviceStack, workerProfile, loginUtil))

        val switchAccountStack = sequenceOf(
            "com.tencent.mm.ui.vk",
            "com.tencent.mm.plugin.setting.ui.setting.SettingsSwitchAccountUI",
        )
        assertTrue(WeChatHooker.shouldSpoofFoldableForStack(switchAccountStack, workerProfile, loginUtil))

        val manualAuthStack = sequenceOf(
            "com.tencent.mm.ui.vk",
            "pd1.g",
            "com.tencent.mm.modelbase.s1",
        )
        assertTrue(
            WeChatHooker.shouldSpoofFoldableForStack(
                classNames = manualAuthStack,
                workerProfileClass = workerProfile,
                loginUtilClass = loginUtil,
                hookedUiClass = "com.tencent.mm.ui.vk",
                manualAuthClass = manualAuth,
            ),
        )
        assertFalse(
            WeChatHooker.shouldSpoofFoldableForStack(
                classNames = manualAuthStack,
                workerProfileClass = workerProfile,
                loginUtilClass = loginUtil,
                hookedUiClass = "com.tencent.mm.ui.vk",
                manualAuthClass = null,
            ),
        )
    }

    @Test
    fun spoofDisabled_forChatFooterDensityVoipAndLauncherUiStacks() {
        val chatFooterStack = sequenceOf(
            "io.github.ezta23x.impadultra.zygisk.ArtHookBridgeRuntime",
            "com.tencent.mm.ui.vk",
            "com.tencent.mm.pluginsdk.ui.chat.ChatFooter",
            "com.tencent.mm.ui.chatting.ChattingUIFragment",
        )
        assertFalse(WeChatHooker.shouldSpoofFoldableForStack(chatFooterStack, workerProfile, loginUtil))

        val densityStack = sequenceOf(
            "com.tencent.mm.ui.vk",
            "gg5.f",
            "com.tencent.mm.ui.LauncherUI",
            "android.app.ActivityThread",
        )
        assertFalse(WeChatHooker.shouldSpoofFoldableForStack(densityStack, workerProfile, loginUtil))

        val voipStack = sequenceOf(
            "com.tencent.mm.ui.vk",
            "com.tencent.mm.plugin.voip.model.v2protocal",
            "com.tencent.mm.plugin.voip.ui.VideoActivity",
        )
        assertFalse(WeChatHooker.shouldSpoofFoldableForStack(voipStack, workerProfile, loginUtil))
    }

    @Test
    fun spoofEnabled_withLibxposedUiWrappersAndDeepFramesAboveWorkerProfile() {
        val lsposedChainStack = sequenceOf(
            "io.github.libxposed.service.XposedBridge",
            "io.github.libxposed.api.XposedInterface",
            "EdHooker_xyz987",
            "io.github.ezta23x.impadultra.hook.WeChatHooker\$hook\$1",
            "com.tencent.mm.ui.vk",
            "com.tencent.mm.ui.vk",
            "com.tencent.mm.ui.vk",
            "com.tencent.mm.app.s7",
            "uu.d1",
        )
        assertTrue(
            WeChatHooker.shouldSpoofFoldableForStack(
                classNames = lsposedChainStack,
                workerProfileClass = workerProfile,
                loginUtilClass = loginUtil,
                hookedUiClass = "com.tencent.mm.ui.vk",
            ),
        )

        val lsposedLoginUtilChain = sequenceOf(
            "io.github.libxposed.service.XposedBridge",
            "LSPHooker_abcdef",
            "io.github.libxposed.api.XposedInterface\$Chain",
            "com.tencent.mm.ui.vk",
            "com.tencent.mm.ui.vk",
            "wc1.h0",
            "com.tencent.mm.plugin.account.ui.LoginUI",
        )
        assertTrue(
            WeChatHooker.shouldSpoofFoldableForStack(
                classNames = lsposedLoginUtilChain,
                workerProfileClass = workerProfile,
                loginUtilClass = loginUtil,
                hookedUiClass = "com.tencent.mm.ui.vk",
            ),
        )

        val deepAuthStack = (1..12).asSequence().map { "com.tencent.mm.wrapper.Helper$it" } +
            sequenceOf("com.tencent.mm.app.s7", "com.tencent.mm.network.j1")
        assertTrue(
            WeChatHooker.shouldSpoofFoldableForStack(
                classNames = deepAuthStack,
                workerProfileClass = workerProfile,
                loginUtilClass = loginUtil,
                hookedUiClass = "com.tencent.mm.ui.vk",
            ),
        )
    }

    @Test
    fun spoofFallsBackToTrue_whenAnchorClassesMissing() {
        val unknownUiStack = sequenceOf("com.tencent.mm.ui.LauncherUI")
        assertTrue(WeChatHooker.shouldSpoofFoldableForStack(unknownUiStack, null, loginUtil))
        assertTrue(WeChatHooker.shouldSpoofFoldableForStack(unknownUiStack, workerProfile, null))
    }

    @Test
    fun hookInstallGate_retriesOnPostAttachAfterEarlyFailureAndLocksAfterSuccess() {
        val gate = WeChatHooker.HookInstallGate()
        val scanFlags = mutableListOf<Boolean>()

        assertFalse(gate.tryInstall(isEarlyAttempt = true) { allowScan ->
            scanFlags += allowScan
            false
        })
        assertFalse(gate.isInstalled)

        assertFalse(gate.tryInstall(isEarlyAttempt = true) { allowScan ->
            scanFlags += allowScan
            false
        })
        assertFalse(gate.isInstalled)

        assertTrue(gate.tryInstall(isEarlyAttempt = false) { allowScan ->
            scanFlags += allowScan
            true
        })
        assertTrue(gate.isInstalled)

        assertTrue(gate.tryInstall(isEarlyAttempt = false) { allowScan ->
            scanFlags += allowScan
            false
        })
        assertTrue(gate.isInstalled)
        assertTrue(scanFlags == listOf(true, false, true))

        val earlySuccessGate = WeChatHooker.HookInstallGate()
        var laterCalls = 0
        assertTrue(earlySuccessGate.tryInstall(isEarlyAttempt = true) { true })
        assertTrue(earlySuccessGate.tryInstall(isEarlyAttempt = false) {
            laterCalls++
            false
        })
        assertTrue(earlySuccessGate.isInstalled)
        assertTrue(laterCalls == 0)
    }
}
