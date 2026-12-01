# I'm Pad Ultra

[![License: GPL-3.0](https://img.shields.io/badge/License-GPL--3.0-blue.svg)](LICENSE)
[![Android API](https://img.shields.io/badge/API-27%2B-brightgreen.svg)](https://developer.android.com/about/versions/oreo/android-8.1)
[![Xposed API](https://img.shields.io/badge/Xposed-API%20101%20%2F%20Zygisk-orange.svg)](https://github.com/LSPosed/LSPosed)
[![GitHub Release](https://img.shields.io/github/v/release/ezta23x/I-Am-Pad-Ultra?label=Release)](https://github.com/ezta23x/I-Am-Pad-Ultra/releases/latest)

在手机端实现主流应用平板多端协同登录的 **Zygisk（首选） + LSPosed（兼容）** 双模式模块。

> [!IMPORTANT]
> **强烈建议优先使用 Zygisk 模式（尤其是 QQ 用户）**：
> 只要手机在 LSPosed 中勾选了 QQ，LSPosed 框架自身注入的 DEX 与 ART Hook 痕迹就无法彻底消除，腾讯安全检测依然可能触发下线风控。
> **Zygisk 模式**会在进程 `fork` 最早期通过写时复制（COW）仅在 QQ 进程内修改系统属性并立即 `dlclose` 卸载自身——**零驻留、零 ART Hook、不改动全局系统属性**。

---

## 下载

- **Zygisk 模块 ZIP（推荐，KernelSU / Magisk Zygisk 刷入）**：[从 GitHub Releases 下载最新 ZIP](https://github.com/ezta23x/I-Am-Pad-Ultra/releases/latest)
- **LSPosed 模块 APK（免刷模块兼容版）**：[GitHub Releases](https://github.com/ezta23x/I-Am-Pad-Ultra/releases/latest) · [LSPosed 模块仓库](https://github.com/Xposed-Modules-Repo/io.github.ezta23x.impadultra/releases)

## 运行模式对比

| 模式 | 产物 | 适用环境 | QQ 稳定性 | 作用域管理 |
| :--- | :--- | :--- | :--- | :--- |
| **Zygisk 模式（推荐）** | `impad.ultra-zygisk-*.zip` | KernelSU (ZygiskNext / ReZygisk) / Magisk Zygisk | **极高（零 Hook COW + 立即 `dlclose`）** | KernelSU WebUI 图形开关（默认仅开 QQ）或编辑 `scope.conf` |
| **LSPosed 模式** | `impad.ultra-*-release.apk` | Root + LSPosed / LSPatch | 一般（受限于框架注入残留，不建议用于 QQ） | 在 LSPosed 管理器中勾选目标应用 |

> [!CAUTION]
> **切勿对同一应用同时启用 Zygisk 与 LSPosed 两套注入**。已在 Zygisk WebUI 开启的应用（如 QQ、微信），请在 LSPosed 中保持**取消勾选**。

---

## v1.5.1 更新亮点

1. **全品牌手机 QQ 平板模式兼容**
   - 小米 / Redmi / POCO、华为、荣耀、三星、联想、多数直板机及部分 vivo 机型在 Zygisk 下保持零 Hook、进程内修改属性后立即卸载；OPPO / 一加 / 真我及部分系统受限机型自动切至极简系统接口兜底，不再挑品牌。
   - 仍强烈建议优先使用 **Zygisk 模式** 运行 QQ，LSPosed 模式因框架驻留无法消除风控。
2. **修复 Zygisk 微信（国内版 & Google Play 版）识别与 UI 问题**
   - 内置独立的 `xposed_api.dex` 并在 `preAppSpecialize` 完成加载与初始化，解决 Play 版等未勾选 LSPosed 环境找不到接口类或受沙盒隔离限制的问题。
   - 保持对微信折叠屏判定的作用域隔离，聊天输入栏、屏幕密度及通话界面与原生手机完全一致。
3. **KernelSU WebUI 精简清爽**
   - 默认仅勾选 QQ，可按需在 KernelSU WebUI 独立开关 11 款支持应用并一键强行停止生效。

---

## 支持应用

| 应用 | 包名 | 说明 |
| :--- | :--- | :--- |
| **QQ** | `com.tencent.mobileqq` | 支持全品牌 Android 手机（**强烈推荐 Zygisk 模式**，小米等机型零 Hook 立即卸载） |
| **微信** | `com.tencent.mm` | 支持国内版与 Google Play 版平板同时登录，聊天 UI 无变形 |
| **TIM** | `com.tencent.tim` | 小米平板 8 机型伪装 + `PadUtil` 布尔判定 + 模型缓存重置 |
| **企业微信** | `com.tencent.wework` | `WeworkServiceImpl.isAndroidPad*` |
| **钉钉** | `com.alibaba.android.rimet` | `isMultiLoginFoldableDevice` |
| **小红书** | `com.xingin.xhs` | `DeviceInfoContainer` 平板设备标识与小米平板 8 型号 |
| **拼多多** | `com.xunmeng.pinduoduo` | 主进程平板判定（Zygisk 子进程自动跳过） |
| **国航之翼** | `com.airchina.wecompro` | `WwUtil.isPadJudge` |
| **粤政易** | `com.zwfw.YueZhengYi` | `WwUtil.isPadJudge` |
| **中建门户** | `com.cscec.portal` | `WwUtil.isPadJudge` |
| **中电建** | `cn.powerchina.pact` | `WwUtil.isPadJudge` |

---

## 使用说明

1. **推荐方案（Zygisk 模式）**：
   - 在 KernelSU / Magisk（需已开启 Zygisk / ZygiskNext / ReZygisk）中刷入 `impad.ultra-zygisk-*.zip` 并重启手机。
   - 默认仅开启 **QQ**；如需启用微信（含 Google Play 版）或其他应用，在 KernelSU 打开本模块 **WebUI**（无 WebUI 环境下可直接编辑 `/data/adb/modules/impad_ultra_zygisk/scope.conf`），保存并强行停止对应应用即可生效。
   - 若此前用 LSPosed 勾选过目标应用，请在 LSPosed 中取消勾选，并在 HMA（隐藏应用列表）中保持对目标应用隐藏相关环境。
2. **兼容方案（LSPosed 模式）**：
   - 安装 `impad.ultra-*-release.apk`，在 LSPosed 中启用模块并仅勾选需要的应用（**不推荐用于 QQ**），强行停止目标应用后使用。

---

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

Zygisk 模块 native 编译与 ZIP 打包参见 [impad-zygisk/README.md](impad-zygisk/README.md)。

## 致谢与协议

- [Houvven/I-Am-Pad](https://github.com/Houvven/I-Am-Pad) — 初代多应用架构基础
- [SymonChu/I-Am-Pad](https://github.com/SymonChu/I-Am-Pad) — 多宿主扩展与 Zygisk 移植架构
- [NKU100/ImPad](https://github.com/NKU100/ImPad) — 枚举校验与原子挂钩思路参考
- [roro2239/TabletHook](https://github.com/roro2239/TabletHook) — 拼多多与微信 `inTabletEnv` 适配参考

本项目遵循 [GPL-3.0](LICENSE) 开源协议，仅供学习与技术研究。
