# I'm Pad Ultra

[![License: GPL-3.0](https://img.shields.io/badge/License-GPL--3.0-blue.svg)](LICENSE)
[![Android API](https://img.shields.io/badge/API-27%2B-brightgreen.svg)](https://developer.android.com/about/versions/oreo/android-8.1)
[![Xposed API](https://img.shields.io/badge/Xposed-API%20101%20%2F%20Zygisk-orange.svg)](https://github.com/LSPosed/LSPosed)
[![GitHub Release](https://img.shields.io/github/v/release/ezta23x/I-Am-Pad-Ultra?label=Release)](https://github.com/ezta23x/I-Am-Pad-Ultra/releases/latest)

在手机端开启 **QQ、微信、TIM、企业微信、钉钉、小红书、拼多多** 等 11 款应用平板多端协同登录的 **Zygisk（首选） + LSPosed（兼容）** 双模式模块。

> [!IMPORTANT]
> **强烈建议优先使用 Zygisk 模式（尤其是 QQ 用户）**：
> 在 LSPosed 中勾选 QQ 无法彻底消除框架自身的注入痕迹，仍可能触发掉线风控。
> **Zygisk 模式**无需安装 LSPosed 即可独立工作：主流机型上对 QQ 仅在当前进程内无感修改平板属性后立即卸载模块本身（零驻留、零 Hook、不改全局系统属性），并可通过 KernelSU WebUI 自由开关各应用。

---

## 下载

- **Zygisk 模块 ZIP（推荐，KernelSU / Magisk Zygisk 刷入）**：[前往 GitHub Releases 下载最新 ZIP](https://github.com/ezta23x/I-Am-Pad-Ultra/releases/latest)
- **LSPosed 模块 APK（免刷模块兼容版）**：[GitHub Releases](https://github.com/ezta23x/I-Am-Pad-Ultra/releases/latest) · [LSPosed 模块仓库](https://github.com/Xposed-Modules-Repo/io.github.ezta23x.impadultra/releases)

## 运行模式对比

| 模式 | 安装包 | 适用环境 | QQ 防风控表现 | 应用开关方式 |
| :--- | :--- | :--- | :--- | :--- |
| **Zygisk 模式（推荐）** | `impad.ultra-zygisk-*.zip` | KernelSU（ZygiskNext / ReZygisk）或 Magisk Zygisk | **极佳（主流机型零 Hook 无感生效后立即卸载）** | KernelSU WebUI 图形开关（默认仅开 QQ）或编辑 `scope.conf` |
| **LSPosed 模式** | `impad.ultra-*-release.apk` | Root + LSPosed / LSPatch | 一般（受限于框架注入残留，不建议用于 QQ） | 在 LSPosed 管理器中勾选目标应用 |

> [!CAUTION]
> **切勿对同一应用同时启用 Zygisk 与 LSPosed**。已在 Zygisk WebUI 中开启的应用（如 QQ、微信），请在 LSPosed 中保持**取消勾选**。

---

## 核心特性

- **全品牌手机 QQ 平板模式**：兼容小米 / Redmi / POCO、华为、荣耀、三星、OPPO / 一加 / 真我、vivo / iQOO、联想及原生类系统，不改手机型号、无需清除 QQ 数据。
- **微信平板协同且界面零变形**：支持手机作为平板同时登录，聊天输入栏、字体大小与音视频通话界面均保持原生手机布局。
- **KernelSU WebUI 简洁可控**：Zygisk 版默认仅开启 QQ；可随时在 WebUI 独立开关 11 款支持应用并一键强行停止生效，无需重启手机。
- **子进程免打扰与防掉线优化**：未启用应用及微信、拼多多后台子进程在 Zygisk 原生层直接卸载跳过，兼顾稳定性与启动速度。

---

## 支持应用（共 11 款）

| 应用 | 包名 | 效果说明 |
| :--- | :--- | :--- |
| **QQ** | `com.tencent.mobileqq` | 开启平板协同在线模式，支持全品牌 Android 手机（**强烈推荐 Zygisk 模式**） |
| **微信** | `com.tencent.mm` | 支持作为平板同时登录，聊天与通话界面保持原生手机布局 |
| **TIM** | `com.tencent.tim` | 开启平板协同在线模式 |
| **企业微信** | `com.tencent.wework` | 开启平板设备多端同时登录 |
| **钉钉** | `com.alibaba.android.rimet` | 开启平板/折叠屏多端同时登录 |
| **小红书** | `com.xingin.xhs` | 开启平板端协同登录适配 |
| **拼多多** | `com.xunmeng.pinduoduo` | 仅在主进程开启平板模式判定，避免后台子进程异常掉线 |
| **国航之翼** | `com.airchina.wecompro` | 开启政企客户端平板多端登录 |
| **粤政易** | `com.zwfw.YueZhengYi` | 开启政企客户端平板多端登录 |
| **中建门户** | `com.cscec.portal` | 开启政企客户端平板多端登录 |
| **中电建** | `cn.powerchina.pact` | 开启政企客户端平板多端登录 |

---

## 使用说明

### 1. Zygisk 模式（推荐）
1. 确保手机已在 KernelSU（安装 ZygiskNext / ReZygisk）或 Magisk 设置中启用 **Zygisk**。
2. 刷入 `impad.ultra-zygisk-*.zip` 并重启手机。
3. 模块默认仅开启 **QQ**；如需开启微信或其他应用，在 KernelSU 中打开本模块的 **WebUI** 勾选对应应用，点击 **「保存并强行停止生效」** 即可（无 WebUI 环境也可直接编辑 `/data/adb/modules/impad_ultra_zygisk/scope.conf`，每行一个包名，保存后强行停止对应应用）。
4. 若此前在 LSPosed 中勾选过相同应用，请务必在 LSPosed 中取消勾选，并在隐藏应用列表（HMA）等工具中保持正常的环境隐藏配置。

### 2. LSPosed 模式（兼容）
1. 安装 `impad.ultra-*-release.apk`，在 LSPosed 管理器中启用本模块。
2. 仅勾选需要开启平板模式的应用（**QQ 用户建议改用上面的 Zygisk 模式**）。
3. 强行停止目标应用后重新打开即可生效。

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

Zygisk 模块架构说明、Rust 原生编译与 ZIP 打包步骤参见 [impad-zygisk/README.md](impad-zygisk/README.md)。

## 致谢与协议

- [Houvven/I-Am-Pad](https://github.com/Houvven/I-Am-Pad) — 初代多应用架构基础
- [SymonChu/I-Am-Pad](https://github.com/SymonChu/I-Am-Pad) — 多宿主扩展与 Zygisk 移植架构参考
- [NKU100/ImPad](https://github.com/NKU100/ImPad) — 枚举校验与原子挂钩思路参考
- [roro2239/TabletHook](https://github.com/roro2239/TabletHook) — 拼多多与微信平板判定思路参考

本项目遵循 [GPL-3.0](LICENSE) 开源协议，仅供学习与技术研究。
