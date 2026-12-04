package io.github.ezta23x.impadultra.hook

import android.app.Activity
import android.util.Log
import io.github.ezta23x.impadultra.BuildConfig
import io.github.ezta23x.impadultra.core.AppHooker
import io.github.ezta23x.impadultra.core.DexMethodCache
import io.github.ezta23x.impadultra.core.afterApplicationAttach
import io.github.ezta23x.impadultra.core.hasAnyClass
import io.github.ezta23x.impadultra.core.hookToReturn
import io.github.ezta23x.impadultra.core.isIgnoredAuxProcess
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.enums.StringMatchType
import org.luckypray.dexkit.wrap.DexMethod
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Modifier

internal class DingTalkHooker : AppHooker {

    override val name: String = "DingTalk"

    companion object {
        private const val TAG = "${BuildConfig.APPLICATION_ID}.DingTalk"
        private const val LOGIN_V3_PACKAGE = "com.alibaba.android.user.login.v3"
        private const val THIRD_PARTY_MANAGER_CLASS = "$LOGIN_V3_PACKAGE.LoginThirdPartyManager"

        private const val KEY_FOLDABLE = "m_d1"
        private const val KEY_SCAN_FLAG = "m_d2"
        private const val KEY_SCAN_LAUNCHER = "m_d3"
        private const val KEY_THIRD_PARTY_HIDE = "m_d4_hide"
        private const val KEY_THIRD_PARTY_SCAN = "m_d4_scan"
        private const val KEY_THIRD_PARTY_CONF = "m_d4_conf"

        internal fun hookScanLoginLauncher(module: XposedModule, method: Method) {
            module.hook(method)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val args = Array<Any?>(chain.args.size) { index ->
                        if (index == 0) true else chain.getArg(index)
                    }
                    @Suppress("UNCHECKED_CAST")
                    chain.proceed(args as Array<Any>)
                }
        }

        internal fun hookThirdPartyListener(
            module: XposedModule,
            method: Method,
            hideOverlayMethod: Method?,
        ) {
            module.hook(method)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val receiver = chain.thisObject ?: return@intercept chain.proceed()
                    hideThirdPartyOverlayIfPossible(module, receiver, hideOverlayMethod)

                    val (delegate, delegateMethod) = findDelegateTarget(
                        receiver = receiver,
                        targetMethod = method,
                        managerClass = hideOverlayMethod?.declaringClass,
                    ) ?: return@intercept chain.proceed()

                    delegateMethod.isAccessible = true
                    val rawArgs = chain.args.toTypedArray()
                    try {
                        delegateMethod.invoke(delegate, *rawArgs)
                    } catch (e: InvocationTargetException) {
                        throw e.targetException ?: e
                    }
                }
        }

        private fun hideThirdPartyOverlayIfPossible(
            module: XposedModule,
            receiver: Any,
            hideOverlayMethod: Method?,
        ) {
            if (hideOverlayMethod == null) return
            val managerClass = hideOverlayMethod.declaringClass
            val managerInstance = receiver.javaClass.declaredFields
                .firstOrNull { field ->
                    field.type == managerClass || field.type.name == THIRD_PARTY_MANAGER_CLASS
                }
                ?.let { field ->
                    runCatching {
                        field.isAccessible = true
                        field.get(receiver)
                    }.getOrNull()
                } ?: return

            runCatching {
                hideOverlayMethod.isAccessible = true
                hideOverlayMethod.invoke(managerInstance, false, false)
            }.onFailure { err ->
                val cause = (err as? InvocationTargetException)?.targetException ?: err
                module.log(Log.WARN, TAG, "Failed to hide DingTalk third-party overlay: ${cause.message}")
            }
        }

        private fun findDelegateTarget(
            receiver: Any,
            targetMethod: Method,
            managerClass: Class<*>?,
        ): Pair<Any, Method>? {
            val fields = receiver.javaClass.declaredFields.sortedByDescending { field ->
                field.type.isInterface && field.type.isAssignableFrom(receiver.javaClass)
            }
            for (field in fields) {
                if (field.type.isPrimitive) continue
                if (field.type == managerClass || field.type.name == THIRD_PARTY_MANAGER_CLASS) continue
                val candidate = runCatching {
                    field.isAccessible = true
                    field.get(receiver)
                }.getOrNull() ?: continue
                if (candidate === receiver) continue

                val matchingMethod = findCompatibleMethod(candidate.javaClass, targetMethod)
                if (matchingMethod != null) {
                    return candidate to matchingMethod
                }
            }
            return null
        }

        private fun findCompatibleMethod(clazz: Class<*>, targetMethod: Method): Method? {
            runCatching {
                return clazz.getMethod(targetMethod.name, *targetMethod.parameterTypes)
            }
            var current: Class<*>? = clazz
            while (current != null && current != Any::class.java) {
                runCatching {
                    return current.getDeclaredMethod(targetMethod.name, *targetMethod.parameterTypes)
                }
                current = current.superclass
            }
            return null
        }

        private fun DexKitBridge.findThirdPartyListenerMethod(
            methodName: String,
            vararg paramTypes: Class<*>,
        ): DexMethod? = findMethod {
            searchPackages(LOGIN_V3_PACKAGE)
            matcher {
                name(methodName)
                paramCount(paramTypes.size)
                if (paramTypes.isNotEmpty()) {
                    paramTypes(*paramTypes)
                }
                returnType(Void.TYPE)
                declaredClass {
                    className("$THIRD_PARTY_MANAGER_CLASS$", StringMatchType.StartsWith)
                }
            }
        }.singleOrNull()?.toDexMethod()
    }

    override fun matchesPackage(packageName: String): Boolean =
        packageName.contains("com.alibaba.android.rimet") ||
            packageName.contains("com.alibaba.dingtalk.global")

    override fun matchesClassLoader(classLoader: ClassLoader?): Boolean =
        classLoader.hasAnyClass("com.alibaba.android.rimet.LauncherApplication")

    override fun hook(
        module: XposedModule,
        param: XposedModuleInterface.PackageReadyParam,
        processName: String?,
    ) {
        if (isIgnoredAuxProcess(processName)) {
            return
        }
        module.afterApplicationAttach(param.classLoader, TAG) { context ->
            val cache = DexMethodCache(module, context)
            val resolved = cache.findOrLoadBatch(
                classLoader = context.classLoader,
                finders = mapOf(
                    KEY_FOLDABLE to {
                        findMethod {
                            searchPackages("com.alibaba.android.dingtalkbase.foldable")
                            matcher {
                                modifiers(Modifier.STATIC)
                                paramCount(1)
                                paramTypes(Activity::class.java)
                                returnType(Boolean::class.javaPrimitiveType!!)
                                usingStrings("isMultiLoginFoldableDevice")
                            }
                        }.single().toDexMethod()
                    },
                ),
                optionalFinders = mapOf(
                    KEY_SCAN_FLAG to {
                        findMethod {
                            matcher {
                                paramCount(0)
                                returnType(Boolean::class.javaPrimitiveType!!)
                                usingStrings("login_foldable_scan_android")
                            }
                        }.singleOrNull()?.toDexMethod()
                    },
                    KEY_SCAN_LAUNCHER to {
                        findMethod {
                            matcher {
                                paramCount(2)
                                paramTypes(
                                    Boolean::class.javaPrimitiveType!!,
                                    Boolean::class.javaPrimitiveType!!,
                                )
                                returnType(Void.TYPE)
                                usingStrings("ClickSignAsTablet")
                            }
                        }.singleOrNull()?.toDexMethod()
                    },
                    KEY_THIRD_PARTY_HIDE to {
                        findMethod {
                            searchPackages(LOGIN_V3_PACKAGE)
                            matcher {
                                declaredClass(THIRD_PARTY_MANAGER_CLASS)
                                paramCount(2)
                                paramTypes(
                                    Boolean::class.javaPrimitiveType!!,
                                    Boolean::class.javaPrimitiveType!!,
                                )
                                returnType(Void.TYPE)
                            }
                        }.singleOrNull()?.toDexMethod()
                    },
                    KEY_THIRD_PARTY_SCAN to {
                        findThirdPartyListenerMethod(
                            methodName = "onScanLoginClicked",
                            Boolean::class.javaPrimitiveType!!,
                            Boolean::class.javaPrimitiveType!!,
                        )
                    },
                    KEY_THIRD_PARTY_CONF to {
                        findThirdPartyListenerMethod(methodName = "onAddConfClicked")
                    },
                ),
            )

            resolved.methods[KEY_FOLDABLE]?.let { method ->
                module.hookToReturn(method, true, protective = true)
            }
            resolved.optionalMethods[KEY_SCAN_FLAG]?.let { method ->
                module.hookToReturn(method, true, protective = true)
            }
            resolved.optionalMethods[KEY_SCAN_LAUNCHER]?.let { method ->
                hookScanLoginLauncher(module, method)
            }

            val hideOverlayMethod = resolved.optionalMethods[KEY_THIRD_PARTY_HIDE]
            resolved.optionalMethods[KEY_THIRD_PARTY_SCAN]?.let { method ->
                hookThirdPartyListener(module, method, hideOverlayMethod)
            }
            resolved.optionalMethods[KEY_THIRD_PARTY_CONF]?.let { method ->
                hookThirdPartyListener(module, method, hideOverlayMethod)
            }
        }
    }
}
