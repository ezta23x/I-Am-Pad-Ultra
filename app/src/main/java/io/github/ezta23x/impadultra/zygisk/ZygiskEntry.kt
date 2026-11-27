@file:Suppress("unused")

package io.github.ezta23x.impadultra.zygisk

import android.content.pm.ApplicationInfo
import android.util.Log
import androidx.annotation.Keep
import io.github.ezta23x.impadultra.bridge.IHookBridge
import io.github.ezta23x.impadultra.core.ZygiskRuntimeInfo
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Zygisk JVM entry point (impadultra edition).
 *
 * Called from Rust postAppSpecialize:
 *   ZygiskEntry.init(processName, dataDir, apkPath)
 */
@Keep
object ZygiskEntry {

    private const val TAG = "ImpZygiskEntry"
    private val entryLock = Any()
    private val moduleStarted = AtomicBoolean(false)

    private val supportedRoots: Set<String> = setOf(
        "com.tencent.mm",
        "com.tencent.mobileqq",
        "com.tencent.tim",
        "com.tencent.wework",
        "com.alibaba.android.rimet",
        "com.airchina.wecompro",
        "com.zwfw.YueZhengYi",
        "cn.powerchina.pact",
        "com.cscec.portal",
        "com.xingin.xhs",
        "com.xunmeng.pinduoduo",
    )

    private fun java.lang.reflect.AccessibleObject.makeAccessibleCompat() {
        if (!isAccessible) {
            @Suppress("DEPRECATION")
            runCatching { isAccessible = true }
        }
    }

    @JvmStatic
    @Keep
    fun init(
        processName: String,
        dataDir: String,
        apkPath: String,
    ) {
        synchronized(entryLock) {
            if (moduleStarted.get()) return

            try {
                Log.i(TAG, "init process=$processName apk=$apkPath dataDir=$dataDir")

                val targetRoot = processName.substringBefore(':')
                if (targetRoot !in supportedRoots) {
                    Log.i(TAG, "unsupported target $targetRoot, skip")
                    return
                }

                ZygiskRuntimeInfo.processName = processName
                ZygiskRuntimeInfo.dataDir = dataDir
                ZygiskRuntimeInfo.apkPath = apkPath

                check(nativeInitialize()) { "failed to init ART hook runtime" }

                val bridge: IHookBridge = ArtHookBridge()
                val embedded = EmbeddedXposedInterface(bridge)

                val loadedApk = Class.forName("android.app.LoadedApk")
                val createAppFactory = loadedApk.getDeclaredMethod(
                    "createAppFactory",
                    ApplicationInfo::class.java,
                    ClassLoader::class.java,
                )
                createAppFactory.makeAccessibleCompat()

                bridge.hookMethod(
                    createAppFactory,
                    object : IHookBridge.IMemberHookCallback {
                        override fun beforeHookedMember(param: IHookBridge.IMemberHookParam) = Unit

                        override fun afterHookedMember(param: IHookBridge.IMemberHookParam) {
                            if (param.throwable != null) return
                            val ai = param.args.getOrNull(0) as? ApplicationInfo ?: return
                            if (ai.packageName != targetRoot) return
                            val factory = param.result ?: return
                            installFinalClassLoaderHook(bridge, embedded, factory, targetRoot, processName)
                        }
                    },
                    priority = 10000,
                )

                moduleStarted.set(true)
            } catch (t: Throwable) {
                moduleStarted.set(false)
                Log.e(TAG, "init failed", t)
            }
        }
    }

    private fun installFinalClassLoaderHook(
        bridge: IHookBridge,
        embedded: EmbeddedXposedInterface,
        appComponentFactory: Any,
        targetRoot: String,
        processName: String,
    ) {
        try {
            val instantiateClassLoader = appComponentFactory.javaClass.getMethod(
                "instantiateClassLoader",
                ClassLoader::class.java,
                ApplicationInfo::class.java,
            )
            instantiateClassLoader.makeAccessibleCompat()

            bridge.hookMethod(
                instantiateClassLoader,
                object : IHookBridge.IMemberHookCallback {
                    override fun beforeHookedMember(param: IHookBridge.IMemberHookParam) = Unit

                    override fun afterHookedMember(param: IHookBridge.IMemberHookParam) {
                        if (param.throwable != null) return
                        val ai = param.args.getOrNull(1) as? ApplicationInfo ?: return
                        if (ai.packageName != targetRoot) return
                        val hostLoader = param.result as? ClassLoader ?: return
                        ModuleActivator.start(bridge, embedded, ai, hostLoader, processName)
                    }
                },
                priority = 10,
            )
        } catch (t: Throwable) {
            Log.e(TAG, "failed to hook instantiateClassLoader", t)
        }
    }

    @JvmStatic
    private external fun nativeInitialize(): Boolean
}
