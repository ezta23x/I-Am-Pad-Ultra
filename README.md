# I'm Pad Ultra

[![License: GPL-3.0](https://img.shields.io/badge/License-GPL--3.0-blue.svg)](LICENSE)
[![Android API](https://img.shields.io/badge/API-27%2B-brightgreen.svg)](https://developer.android.com/about/versions/oreo/android-8.1)
[![Xposed API](https://img.shields.io/badge/Xposed-API%20100%20%2F%20Zygisk-orange.svg)](https://github.com/LSPosed/LSPosed)

在手机端实现主流应用平板多端协同登录的 Xposed（LSPosed）与 Zygisk 免框架模块。

## 运行模式

| 模式 | 产物 | 适用环境 | 作用域管理 |
| :--- | :--- | :--- | :--- |
| **LSPosed 模块** | `app-release.apk` | Root + LSPosed / LSPatch | 在 LSPosed 中勾选目标应用 |
| **Zygisk 模块** | `impad-zygisk.zip` | Magisk Zygisk / KernelSU（无需 LSPosed） | 内置白名单按进程自动过滤，详见 [impad-zygisk](impad-zygisk/README.md) |

## 核心特性

- **QQ `:MSF` 进程隔离与零常驻扫描**
  - 仅作用于 `com.tencent.mobileqq:MSF` 进程，不修改 `Build.MODEL` 与系统平板属性。
  - 在 `QFixApplicationImplProxy.attachBaseContext` 后优先读取缓存；命中缓存时不加载 `libdexkit.so`，未命中时临时扫描并在完成后立即释放 `DexKitBridge`。
  - 结合 `"PadUtil"` / `"context is null"` 字符串与字段/调用结构校验定位设备类型枚举，多候选时安全跳过。
- **隐蔽缓存与痕迹清理**
  - 使用 `code_cache/.oat_profile_meta` 存储按宿主版本号、更新时间戳与模块版本校验的缓存键值，替代常规 `shared_prefs` 存储。
  - 启动时清理历史版本的 `IAMPAD_dexkit.xml` 与 `files/impad` 目录残留。
- **Tinker 热补丁与多进程时序修复**
  - `afterApplicationAttach` 显式传入宿主 `ClassLoader`，并在 `TinkerApplication.onBaseContextAttached` 执行完成（`chain.proceed()`）后回调，兼容微信/企微热补丁加载时序。
  - 过滤 `Process.isIsolated()` 沙盒进程；微信与拼多多限制仅主进程注入，并移除拼多多无缓存诊断日志 Hook。
- **Zygisk 桥接稳定性**
  - 修复 `EmbeddedXposedInterface.proceed()` 在 `void` 与静态方法上的空指针问题，统一 `ExceptionMode.PROTECTIVE` 容错与构建脚本 `.sha256` 校验。

## 支持应用

| 应用 | 包名 | 适配机制 |
| :--- | :--- | :--- |
| **QQ** | `com.tencent.mobileqq` | 仅 `:MSF` 进程注入，锁定 `TABLET` 枚举 |
| **TIM** | `com.tencent.tim` | 平板机型伪装 + `PadUtil` 布尔判定 + 模型缓存重置 |
| **微信** | `com.tencent.mm` | 主进程注入，`CgiCheckLoginAsPad` + 折叠屏/平板判定 |
| **企业微信** | `com.tencent.wework` | `WeworkServiceImpl.isAndroidPad*` |
| **钉钉** | `com.alibaba.android.rimet` | `isMultiLoginFoldableDevice` |
| **小红书** | `com.xingin.xhs` | `DeviceInfoContainer` 平板设备标识与型号伪装 |
| **拼多多** | `com.xunmeng.pinduoduo` | 主进程缓存平板判定 |
| **国航之翼** | `com.airchina.wecompro` | `WwUtil.isPadJudge` |
| **粤政易** | `com.zwfw.YueZhengYi` | `WwUtil.isPadJudge` |
| **中建** | `com.cscec.portal` | `WwUtil.isPadJudge` |
| **中电建** | `cn.powerchina.pact` | `WwUtil.isPadJudge` |

## 使用说明

1. 从 [Releases](https://github.com/ezta23x/I-Am-Pad_Ultra/releases) 下载对应版本的 APK（LSPosed 模式）或 Zygisk ZIP 刷入包（免框架模式）。
2. 请勿在同一宿主应用上同时启用多个同类平板模式模块。
3. 首次启用或宿主更新后建议流程（以 QQ 为例）：
   - 在 HMA（隐藏应用列表）中对目标应用隐藏本模块，并确认 Root 隐藏配置正常。
   - 冷启动一次 QQ 至登录界面以生成方法缓存，随后彻底结束 QQ 进程再重新打开扫码登录。

## 本地构建

```bash
# 运行单元测试并构建 Debug / Release APK
./gradlew testDebugUnitTest assembleDebug assembleRelease

# 使用自定义签名配置构建已签名 Release APK
./gradlew assembleRelease \
  -PreleaseStoreFile=/path/to/keystore.jks \
  -PreleaseStorePassword=<store-password> \
  -PreleaseKeyAlias=<key-alias> \
  -PreleaseKeyPassword=<key-password>
```

Zygisk 模块编译与打包步骤参见 [impad-zygisk/README.md](impad-zygisk/README.md)。

## 致谢与协议

- [Houvven/I-Am-Pad](https://github.com/Houvven/I-Am-Pad) — 初代多应用架构基础
- [SymonChu/I-Am-Pad](https://github.com/SymonChu/I-Am-Pad) — 多宿主扩展与 Zygisk 移植架构
- [NKU100/ImPad](https://github.com/NKU100/ImPad) — QQ `:MSF` 进程隔离与结构校验方案参考
- [roro2239/TabletHook](https://github.com/roro2239/TabletHook) — 拼多多等应用适配参考

本项目遵循 [GPL-3.0](LICENSE) 开源协议，仅供学习与技术研究。
