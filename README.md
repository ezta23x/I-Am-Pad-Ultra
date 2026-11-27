# I'm Pad Ultra

在手机上实现平板登录的 Xposed / LSPosed（及免框架 Zygisk）模块，包名为 `io.github.ezta23x.impadultra`，可与原版 `impad pro` 独立安装共存。

本项目基于 [SymonChu/I-Am-Pad](https://github.com/SymonChu/I-Am-Pad)（原上游为 [Houvven/I-Am-Pad](https://github.com/Houvven/I-Am-Pad)）重构，结合 [NKU100/ImPad](https://github.com/NKU100/ImPad)（1.1.3）的 QQ `:MSF` 进程隔离与枚举定位思路，修复了多项隐藏 Bug 与反检测风控隐患。

## ✨ 相比原版的核心改进

- **独立包名与防冲突**：包名改为 `io.github.ezta23x.impadultra`，Zygisk 模块 ID 改为 `impad_ultra_zygisk`，不再与 `io.github.symonchu.impadpro` 发生签名或模块覆盖冲突。
- **QQ `:MSF` 隐蔽缓存与反检测强化**：
  - 仅作用于 `com.tencent.mobileqq:MSF` 进程，**不修改** `Build.MODEL` / `ro.build.characteristics`。
  - 拦截 `QFixApplicationImplProxy.attachBaseContext` 后，先查询缓存；**命中缓存时不再加载 `libdexkit.so` 进入 `:MSF` 进程内存**，仅在首次或宿主更新时临时加载并立即释放 `DexKitBridge`。
  - 使用精确字符串匹配（`"PadUtil"`, `"context is null"`）及结构校验（自类枚举字段读取 + `AtomicBoolean` 读取 + 同类 `(Context) -> void` 初始化调用），多候选时安全退出避免误 Hook。
- **无痕缓存与自动清理**：
  - 放弃容易被安全 SDK 扫描的 `shared_prefs/IAMPAD_dexkit.xml`，改用 `code_cache/.oat_profile_meta` 存储精简键值，随宿主版本/更新时间戳/模块版本变化自动失效。
  - 启动时自动清理旧模块遗留的 `IAMPAD_dexkit.xml` 与 `files/impad/` 目录痕迹。
- **修复上游历史 Bug**：
  - **Tinker 热补丁 `ClassLoader` 时序修复**：`afterApplicationAttach` 传入宿主 `ClassLoader` 并在 `TinkerApplication.onBaseContextAttached` 执行完成（`chain.proceed()`）后回调，避免无参 `toClassOrNull()` 恒空或抢跑于热补丁加载前的问题。
  - **拼多多去重与稳定性加固**：移除会无缓存全盘扫描 DexKit、向登录/凭证/Token 方法挂冗余 Hook 的纯调试诊断探针；仅在主进程缓存拦截平板判定，并同步 `ro.build.characteristics=tablet` 保证与后台 `:titan` 进程特征一致。
  - **进程过滤与 API 27 兼容**：过滤 `Process.isIsolated()` 沙盒进程；微信仅注入主进程避免污染 `:appbrand` / `:push`；`ProcessResolver` 兼容 API 27 并以 `/proc/self/cmdline` 兜底。
  - **Zygisk 桥接与刷入修复**：修复 `EmbeddedXposedInterface.proceed()` 在 `void`/静态方法上的 `NullPointerException`，完善 `ExceptionMode.PROTECTIVE`，补齐 `build-module.sh` `.sha256` 校验并清理 `customize.sh` 失效文件提取项。

## 🗂️ 模块化目录结构

```text
app/src/main/java/io/github/ezta23x/impadultra/
├── HookEntrance.kt                # Xposed 入口（onModuleLoaded / onPackageReady 路由）
├── core/                          # 通用运行时基础设施
│   ├── AppHooker.kt               # 宿主适配接口
│   ├── ProcessResolver.kt         # 多进程名称解析（ModuleLoadedParam / API 28+ / cmdline）
│   ├── DexKitLoader.kt            # 线程安全 libdexkit.so 加载 + Zygisk APK 解压回退
│   ├── DexMethodCache.kt          # code_cache 版本指纹缓存 + 历史痕迹清理
│   ├── HookExtensions.kt          # afterApplicationAttach / PROTECTIVE hook 扩展
│   └── DeviceSpoofer.kt           # 机型与系统属性伪装（仅用于 TIM / 小红书）
├── hook/                          # 各宿主独立适配器
│   ├── QqHooker.kt                # QQ (:MSF 隔离 + QFix + 结构校验 + 零 libdexkit 缓存命中)
│   ├── TimHooker.kt               # TIM (机型/属性伪装 + PadUtil 布尔方法 + 缓存重置)
│   ├── WeChatHooker.kt            # 微信 (主进程隔离 + CgiCheckLoginAsPad + 折叠屏判定)
│   ├── WeWorkHooker.kt            # 企业微信
│   ├── DingTalkHooker.kt          # 钉钉
│   ├── XhsHooker.kt               # 小红书
│   ├── PddHooker.kt               # 拼多多 (主进程缓存平板判定 + ro.build.characteristics 一致性)
│   └── CustomWeWorkHooker.kt      # 定制企微（国航之翼、粤政易、中电建、中建）
├── bridge/                        # Zygisk Hook/Loader 抽象接口
└── zygisk/                        # Zygisk ART Hook 桥接与 EmbeddedXposedInterface 实现
```

## 📱 支持应用（11 个宿主）

| 应用 | 包名 | 策略说明 |
| :--- | :--- | :--- |
| **QQ** | `com.tencent.mobileqq` | 仅 `:MSF` 进程注入，锁定 `TABLET` 枚举，不改机型 |
| **TIM** | `com.tencent.tim` | 伪装平板机型与 `PadUtil` 布尔判定 |
| **微信** | `com.tencent.mm` | 主进程注入，`CgiCheckLoginAsPad` + 折叠屏判定（含 8.0.78+ 反查） |
| **企业微信** | `com.tencent.wework` | `WeworkServiceImpl.isAndroidPad*` |
| **钉钉** | `com.alibaba.android.rimet` | `isMultiLoginFoldableDevice` |
| **小红书** | `com.xingin.xhs` | `DeviceInfoContainer` 固定 `"pad"` 与平板型号 |
| **拼多多** | `com.xunmeng.pinduoduo` | 主进程缓存平板判定 + `ro.build.characteristics=tablet` 一致性（移除无缓存诊断探针） |
| **国航之翼** | `com.airchina.wecompro` | `WwUtil.isPadJudge` |
| **粤政易** | `com.zwfw.YueZhengYi` | `WwUtil.isPadJudge` |
| **中建** | `com.cscec.portal` | `WwUtil.isPadJudge` |
| **中电建** | `cn.powerchina.pact` | `WwUtil.isPadJudge` |

## 📦 安装与防风控迁移指南（必读）

1. 确保手机已 Root 并安装 **LSPosed**（或使用 [impad-zygisk](impad-zygisk/README.md) 免框架模式）。
2. 安装本模块的已签名 Release APK（包名 `io.github.ezta23x.impadultra`）。
3. **从旧版 `impad pro` / `ImPad` 迁移时**：
   - 在 LSPosed 中**停用并卸载旧模块**（避免公有包名与多模块 Hook 冲突）。
   - 若此前曾用改机型模块（如 `23046RP50C`）登录过 QQ，建议先备份聊天记录并**清除 QQ 全部数据**，消除旧指纹残留。
   - 在 **隐藏应用列表（HMA）** 中对 QQ 隐藏本模块，并确保 Shamiko / Zygisk Assistant 正常隐藏 Root。
   - 启用 **I'm Pad Ultra** 并勾选所需作用域后，**先冷启动一次 QQ 到登录页**让模块写入方法缓存，随后**强行停止 QQ 再重新打开扫码登录**（此时 `:MSF` 全程不加载 `libdexkit.so`）。
4. ⚠️ 请勿与其他同类平板模式模块同时勾选同一宿主应用。

## 🛠️ 本地编译与签名

```bash
# 本地编译并测试
./gradlew testDebugUnitTest assembleDebug assembleRelease

# 使用本地 JKS 签名（默认读取 ~/impad-keystore/impad-ultra-release.jks）
./scripts/sign-apk.sh
```

CI（[android.yml](.github/workflows/android.yml)）在配置 `ANDROID_SIGNING_KEY` 等 Secrets 并推送 `v*` tag 时会自动签名并发布 APK 与 Zygisk ZIP 到 GitHub Releases。

## 🙏 致谢与协议

- 感谢 **[SymonChu/I-Am-Pad](https://github.com/SymonChu/I-Am-Pad)** 与 **[Houvven/I-Am-Pad](https://github.com/Houvven/I-Am-Pad)** 提供多应用架构底座。
- 感谢 **[NKU100/ImPad](https://github.com/NKU100/ImPad)** 提供 QQ `:MSF` 隔离与枚举识别思路参考。

本项目采用 **GPL-3.0** 开源协议，仅供学习与技术交流使用。
