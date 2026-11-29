# I'm Pad Ultra

[![License: GPL-3.0](https://img.shields.io/badge/License-GPL--3.0-blue.svg)](LICENSE)
[![Android API](https://img.shields.io/badge/API-27%2B-brightgreen.svg)](https://developer.android.com/about/versions/oreo/android-8.1)
[![Xposed API](https://img.shields.io/badge/Xposed-API%20101%20%2F%20Zygisk-orange.svg)](https://github.com/LSPosed/LSPosed)
[![GitHub Release](https://img.shields.io/github/v/release/ezta23x/I-Am-Pad-Ultra?label=Release)](https://github.com/ezta23x/I-Am-Pad-Ultra/releases/latest)

在手机端实现主流应用平板多端协同登录的 Xposed（LSPosed）与 Zygisk 免框架模块。

## 下载

- **GitHub Releases（APK & Zygisk ZIP）**：[下载最新版本](https://github.com/ezta23x/I-Am-Pad-Ultra/releases/latest) · [查看全部版本](https://github.com/ezta23x/I-Am-Pad-Ultra/releases)
- **LSPosed 模块仓库**：[Xposed-Modules-Repo / io.github.ezta23x.impadultra](https://github.com/Xposed-Modules-Repo/io.github.ezta23x.impadultra/releases)

## 运行模式

| 模式 | 产物 | 适用环境 | 作用域管理 |
| :--- | :--- | :--- | :--- |
| **LSPosed 模块** | `impad.ultra-*-release.apk` | Root + LSPosed / LSPatch | 在 LSPosed 中勾选目标应用 |
| **Zygisk 模块** | `impad.ultra-zygisk-*.zip` | Magisk Zygisk / KernelSU（无需 LSPosed） | 内置 `preAppSpecialize` 白名单过滤，仅注入目标宿主，详见 [impad-zygisk](impad-zygisk/README.md) |

## 核心特性

- **QQ 全渠道自洽伪装（小米平板 8 `25097RP43C` / `yupei`）与零常驻扫描**
  - 覆盖 QQ 全非隔离进程，保持主进程、`:MSF` 与安全子进程设备画像一致。
  - **Native C 层穿透拦截**：随模块内置 16KB 页对齐的 `libimpad_native.so`，通过 `dl_iterate_phdr` + `dlopen` / `android_dlopen_ext` 刷新 PLT/GOT，拦截 `libfekit.so`、`libqimei.so`、`libturing*.so`、`libkernel.so` 等对 `__system_property_get` / `__system_property_find` / `__system_property_read` / `__system_property_read_callback` 的读取。
  - **Java / Pandora 双封口**：覆盖 `android.os.Build`（含反射 `Build.getString`）、`SystemProperties.get` / `getInt("persist.sys.muiltdisplay_type")`、`Settings` 设备名与 `DeviceInfoMonitor`（`getModel` / 系统属性 / memory cache），消除旧缓存回流。
  - **协议锁与低痕迹**：通过 `QFixApplicationImplProxy` 桥接定位并缓存 `PadUtil` `TABLET` 枚举；命中缓存后不再加载 `libdexkit.so`。
- **微信单次扫描原子挂钩与热补丁感知**
  - 限制仅主进程注入；冷启动时单次 `DexKitBridge` 扫描同时解析 `CgiCheckLoginAsPad` 与折叠屏/平板判定（含 8.0.78+ 反查及 `"inTabletEnv"` 兜底），任一缺失即放弃挂钩，避免半残状态暴露。
  - `code_cache/.oat_profile_meta` 指纹同时纳入宿主版本号、更新时间戳、`tinker` 热补丁目录变更及模块版本，热更后自动失效重扫，并用进程/线程隔离临时文件避免多进程写冲突。
- **Zygisk 前置过滤与稳定性修复**
  - `do_pre_app_specialize` 前置校验 11 宿主包名白名单与隔离沙盒 UID，非目标应用直接 `dlclose` 卸载，零文件写入、零内存驻留。
  - 修复 `EmbeddedXposedInterface.proceed()` 在 `void` 与静态方法上的空指针问题，适配 libxposed API 101+，清理拼多多无缓存诊断日志 Hook。

## 支持应用

| 应用 | 包名 | 适配机制 |
| :--- | :--- | :--- |
| **QQ** | `com.tencent.mobileqq` | Native/Java/Pandora 小米平板 8 全字段画像 + `PadUtil` `TABLET` 枚举 |
| **TIM** | `com.tencent.tim` | 小米平板 8 机型伪装 + `PadUtil` 布尔判定 + 模型缓存重置 |
| **微信** | `com.tencent.mm` | 主进程原子挂钩，`CgiCheckLoginAsPad` + 折叠屏/`inTabletEnv` 判定 |
| **企业微信** | `com.tencent.wework` | `WeworkServiceImpl.isAndroidPad*` |
| **钉钉** | `com.alibaba.android.rimet` | `isMultiLoginFoldableDevice` |
| **小红书** | `com.xingin.xhs` | `DeviceInfoContainer` 平板设备标识与小米平板 8 型号 |
| **拼多多** | `com.xunmeng.pinduoduo` | 主进程缓存平板判定 |
| **国航之翼** | `com.airchina.wecompro` | `WwUtil.isPadJudge` |
| **粤政易** | `com.zwfw.YueZhengYi` | `WwUtil.isPadJudge` |
| **中建** | `com.cscec.portal` | `WwUtil.isPadJudge` |
| **中电建** | `cn.powerchina.pact` | `WwUtil.isPadJudge` |

## 使用说明

1. 从 [Releases](https://github.com/ezta23x/I-Am-Pad-Ultra/releases) 下载对应版本的 APK（LSPosed 模式）或 Zygisk ZIP 刷入包（免框架模式）。
2. 请勿在同一宿主应用上同时启用多个同类平板模式模块。
3. 首次启用或从旧版迁移时建议流程（以 QQ 为例）：
   - 在 HMA（隐藏应用列表）中对目标应用隐藏本模块，并确认 Root 隐藏配置正常。
   - **彻底清除一次 QQ 应用数据**（清除历史手机指纹生成的 QIMEI 与 Pandora 旧缓存），随后冷启动至登录界面再正常登录。

## 本地构建

```bash
# 运行单元测试并构建 Debug / Release APK（需 NDK 27.2.12479018 + CMake 3.22.1）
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
- [NKU100/ImPad](https://github.com/NKU100/ImPad) — QQ 枚举结构校验与原子挂钩思路参考
- [roro2239/TabletHook](https://github.com/roro2239/TabletHook) — 拼多多与微信 `inTabletEnv` 适配参考

本项目遵循 [GPL-3.0](LICENSE) 开源协议，仅供学习与技术研究。
