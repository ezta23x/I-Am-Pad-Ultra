package io.github.ezta23x.impadultra.zygisk

import io.github.ezta23x.impadultra.bridge.IHookBridge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtHookBridgeFixTest {

    private object InitProbeFlags {
        var staticTargetInit = false
        var instanceTargetInit = false
    }

    @Suppress("unused")
    private class StaticTarget {
        companion object {
            init {
                InitProbeFlags.staticTargetInit = true
            }

            @JvmStatic
            fun staticTarget(): String = "ok"
        }
    }

    @Suppress("unused")
    private class InstanceTarget {
        companion object {
            init {
                InitProbeFlags.instanceTargetInit = true
            }
        }

        fun instanceMethod(): String = "ok"
    }

    @Suppress("unused")
    private class FailingStaticTarget {
        companion object {
            init {
                error("clinit boom")
            }

            @JvmStatic
            fun failingStatic(): String = "never"
        }
    }

    @Suppress("unused")
    private class DispatchTarget {
        var originalCalls = 0

        fun targetMethod(x: Int): String {
            originalCalls++
            return "orig-$x"
        }
    }

    @Test
    fun ensureStaticClassInitialized_initializesStaticTargetClassOnce() {
        val loader = ArtHookBridgeFixTest::class.java.classLoader
        val cls = Class.forName("${ArtHookBridgeFixTest::class.java.name}\$StaticTarget", false, loader)
        val method = cls.getDeclaredMethod("staticTarget")

        assertFalse(InitProbeFlags.staticTargetInit)
        assertTrue(ArtHookBridge.ensureStaticClassInitialized(method))
        assertTrue(InitProbeFlags.staticTargetInit)
    }

    @Test
    fun ensureStaticClassInitialized_skipsInstanceMethodWithoutClinit() {
        val loader = ArtHookBridgeFixTest::class.java.classLoader
        val cls = Class.forName("${ArtHookBridgeFixTest::class.java.name}\$InstanceTarget", false, loader)
        val method = cls.getDeclaredMethod("instanceMethod")

        assertFalse(InitProbeFlags.instanceTargetInit)
        assertTrue(ArtHookBridge.ensureStaticClassInitialized(method))
        assertFalse(InitProbeFlags.instanceTargetInit)
    }

    @Test
    fun ensureStaticClassInitialized_returnsFalseWithoutCrashingWhenClinitThrows() {
        val loader = ArtHookBridgeFixTest::class.java.classLoader
        val cls = Class.forName("${ArtHookBridgeFixTest::class.java.name}\$FailingStaticTarget", false, loader)
        val method = cls.getDeclaredMethod("failingStatic")

        assertFalse(ArtHookBridge.ensureStaticClassInitialized(method))
    }

    @Test
    fun dispatch_executesCallbackAddedDynamicallyDuringBeforeHookedMember() {
        val target = DispatchTarget()
        val method = DispatchTarget::class.java.getDeclaredMethod("targetMethod", Int::class.javaPrimitiveType)
        val hookId = ArtHookBridgeRuntime.register(method, method, null)
        val events = mutableListOf<String>()

        try {
            val dynamicCallback = object : IHookBridge.IMemberHookCallback {
                override fun beforeHookedMember(param: IHookBridge.IMemberHookParam) {
                    events.add("B.before")
                }

                override fun afterHookedMember(param: IHookBridge.IMemberHookParam) {
                    events.add("B.after")
                }
            }

            val bootstrapCallback = object : IHookBridge.IMemberHookCallback {
                override fun beforeHookedMember(param: IHookBridge.IMemberHookParam) {
                    events.add("A.before")
                    ArtHookBridgeRuntime.addCallback(hookId, dynamicCallback, priority = 0)
                }

                override fun afterHookedMember(param: IHookBridge.IMemberHookParam) {
                    events.add("A.after")
                }
            }

            ArtHookBridgeRuntime.addCallback(hookId, bootstrapCallback, priority = 10000)

            val result = ArtHookBridgeRuntime.dispatch(hookId, target, arrayOf(7))
            assertEquals("orig-7", result)
            assertEquals(1, target.originalCalls)
            assertEquals(listOf("A.before", "B.before", "B.after", "A.after"), events)
        } finally {
            ArtHookBridgeRuntime.unregister(hookId)
        }
    }
}
