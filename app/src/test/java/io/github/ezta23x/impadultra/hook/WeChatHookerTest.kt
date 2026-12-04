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
    fun spoofEnabled_forAuthAutoAuthNetworkAndObfuscatedStacks() {
        val workerStack = sequenceOf(
            "io.github.ezta23x.impadultra.hook.WeChatHooker\$hook\$1",
            "io.github.ezta23x.impadultra.zygisk.ArtHookBridgeRuntime",
            "java.lang.reflect.Method",
            "io.github.ezta23x.impadultra.zygisk.WkBr1",
            "com.tencent.mm.ui.ok",
            "com.tencent.mm.app.s7",
            "com.tencent.mm.app.MMApplicationLike",
        )
        assertTrue(WeChatHooker.shouldSpoofFoldableForStack(workerStack, workerProfile, "com.tencent.mm.ui.ok"))

        val loginLaunchedFromLauncher = sequenceOf(
            "com.tencent.mm.ui.ok",
            "com.tencent.mm.plugin.account.ui.LoginUI",
            "com.tencent.mm.ui.LauncherUI",
        )
        assertTrue(WeChatHooker.shouldSpoofFoldableForStack(loginLaunchedFromLauncher, workerProfile, "com.tencent.mm.ui.ok"))

        val autoAuthStack = sequenceOf(
            "com.tencent.mm.ui.ok",
            "pd1.g",
            "com.tencent.mm.modelbase.s1",
            "com.tencent.mm.network.MMNativeNetComm",
        )
        assertTrue(WeChatHooker.shouldSpoofFoldableForStack(autoAuthStack, workerProfile, "com.tencent.mm.ui.ok"))

        val obfuscatedHelperStack = sequenceOf(
            "com.tencent.mm.ui.ok",
            "wc1.h0",
            "com.tencent.mm.kernel.g",
        )
        assertTrue(WeChatHooker.shouldSpoofFoldableForStack(obfuscatedHelperStack, null, "com.tencent.mm.ui.ok"))
    }

    @Test
    fun spoofDisabled_forAllNineUiDenylistGroupsAndChatFooter() {
        val uiStacks = listOf(
            sequenceOf("com.tencent.mm.ui.ok", "com.tencent.mm.plugin.finder.feed.ui.FinderHomeUI"),
            sequenceOf("com.tencent.mm.ui.ok", "com.tencent.mm.live.core.view.LiveVideoView"),
            sequenceOf("com.tencent.mm.ui.ok", "com.tencent.mm.pluginsdk.ui.chat.ChatFooter", "com.tencent.mm.ui.chatting.ChattingUIFragment"),
            sequenceOf("com.tencent.mm.ui.ok", "gg5.f", "com.tencent.mm.ui.LauncherUI", "android.app.ActivityThread"),
            sequenceOf("com.tencent.mm.ui.ok", "com.tencent.mm.ui.NewChattingTabUI"),
            sequenceOf("com.tencent.mm.ui.ok", "com.tencent.mm.ui.conversation.MainUI"),
            sequenceOf("com.tencent.mm.ui.ok", "com.tencent.mm.plugin.sns.ui.SnsTimeLineUI"),
            sequenceOf("com.tencent.mm.ui.ok", "com.tencent.mm.plugin.appbrand.ui.AppBrandUI"),
            sequenceOf("com.tencent.mm.ui.ok", "com.tencent.mm.plugin.voip.model.v2protocal"),
            sequenceOf("com.tencent.mm.ui.ok", "com.tenpay.android.wechat.MyKeyboardWindow"),
            sequenceOf("com.tencent.mm.ui.ok", "com.tencent.mm.plugin.gallery.ui.AlbumPreviewUI"),
            sequenceOf("com.tencent.mm.ui.ok", "com.tencent.mm.plugin.recordvideo.activity.MMRecordUI"),
            sequenceOf("com.tencent.mm.ui.ok", "com.tencent.mm.plugin.textstatus.ui.TextStatusEditActivity"),
            sequenceOf("com.tencent.mm.ui.ok", "com.tencent.mm.plugin.webview.ui.tools.WebViewUI"),
            sequenceOf("com.tencent.mm.ui.ok", "com.tencent.mm.plugin.profile.ui.ContactInfoUI"),
            sequenceOf("com.tencent.mm.ui.ok", "com.tencent.mm.framework.app.UIPageFragmentActivity"),
        )
        for (stack in uiStacks) {
            assertFalse(
                "Expected UI stack to be excluded from foldable spoofing",
                WeChatHooker.shouldSpoofFoldableForStack(stack, workerProfile, "com.tencent.mm.ui.ok"),
            )
        }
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
