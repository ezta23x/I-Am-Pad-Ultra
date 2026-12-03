[简体中文](README.md) | [English](README_EN.md)

# I'm Pad Ultra

[![License: GPL-3.0](https://img.shields.io/badge/License-GPL--3.0-blue.svg)](LICENSE)
[![Android API](https://img.shields.io/badge/API-27%2B-brightgreen.svg)](https://developer.android.com/about/versions/oreo/android-8.1)
[![Mode](https://img.shields.io/badge/Mode-Zygisk%20%7C%20LSPosed-orange.svg)](https://github.com/ezta23x/I-Am-Pad-Ultra/releases/latest)
[![Release](https://img.shields.io/github/v/release/ezta23x/I-Am-Pad-Ultra?label=Release)](https://github.com/ezta23x/I-Am-Pad-Ultra/releases/latest)

**Android Zygisk & LSPosed 平板多端协同登录模块** · Enable Pad / tablet multi-device co-login on Android phones for QQ, WeChat, TIM, WeCom, DingTalk, Xiaohongshu, and Pinduoduo while keeping the native phone UI and hardware identity.

---

## 项目简介

多数移动应用限制同一账号仅能在一台手机登录，但允许与一台平板同时在线。**I'm Pad Ultra** 让当前手机以平板协同端身份登录目标应用，实现两台手机同时在线与消息同步，同时最大程度保留手机端原生界面排版、屏幕密度与设备硬件标识。

---

## 运行模式与下载

提供 **Zygisk** 与 **LSPosed** 两种安装形态，共用同一套宿主适配代码（[GitHub Releases](https://github.com/ezta23x/I-Am-Pad-Ultra/releases/latest) 与 [LSPosed 模块仓库](https://github.com/Xposed-Modules-Repo/io.github.ezta23x.impadultra/releases) 均提供双产物下载；APK 完整包含 `arm64-v8a` / `armeabi-v7a` / `x86` / `x86_64` 四架构原生库）：

| 模式 | 下载产物 | 运行环境 | 适用说明 |
| :--- | :--- | :--- | :--- |
| **Zygisk 模式** | `impad.ultra-zygisk-*.zip` | KernelSU（ZygiskNext / ReZygisk）或 Magisk Zygisk | 免框架独立运行，主流机型下 QQ / TIM 零驻留且无框架注入痕迹，未勾选应用零占用 |
| **LSPosed 模式** | `impad.ultra-*-release.apk` | Root + LSPosed / LSPatch | 适合已部署 LSPosed 环境的用户；框架自身注入痕迹无法消除，用于 QQ / TIM 仍可能因风控触发下线 |

> **切勿双开**：两种模式均可单独运行全部支持应用；**同一应用请勿同时在 Zygisk WebUI 与 LSPosed 中启用**。

---

## 支持应用与适配基线

| 应用 | 包名 | 适配验证版本 | 说明 |
| :--- | :--- | :--- | :--- |
| **QQ** | `com.tencent.mobileqq` | `9.3.90` | 全品牌手机平板协同登录（不改 `Build.MODEL` 与 `Pandora`） |
| **TIM** | `com.tencent.tim` | `4.1.0` | 全品牌手机平板协同登录 |
| **微信** | `com.tencent.mm` | `8.0.80` | 作为平板同时登录，保留手机端 UI 与 `:push` 后台保活 |
| **企业微信** | `com.tencent.wework` | `5.0.13` | 开启平板端多设备同时在线 |
| **钉钉** | `com.alibaba.android.rimet` | `9.0.10` | 开启多端同时登录 |
| **小红书** | `com.xingin.xhs` | `9.54.1` | 开启平板端多设备登录 |
| **拼多多** | `com.xunmeng.pinduoduo` | `8.34.0` | 主进程平板登录，保持手机端商品流排版 |
| **政企定制端** | `com.airchina.wecompro` / `com.zwfw.YueZhengYi` / `com.cscec.portal` / `cn.powerchina.pact` | — | 国航之翼、粤政易、中建门户、中电建平板协同登录 |

---

## 安装与使用

### Zygisk 模式
1. 在 KernelSU（需安装 ZygiskNext 或 ReZygisk）或 Magisk（需开启 Zygisk）中刷入 `impad.ultra-zygisk-*.zip` 并重启手机。
2. 默认仅启用 **QQ**。如需启用其他应用，在 KernelSU 模块列表打开本模块的 **WebUI**，勾选目标应用后点击 **「保存」**，模块会自动强行停止对应应用使其生效。
3. 无 WebUI 环境可直接编辑 `/data/adb/modules/impad_ultra_zygisk/scope.conf`（每行一个包名），保存后强行停止目标应用即可生效。

### LSPosed 模式
1. 安装 `impad.ultra-*-release.apk` 并在 LSPosed 管理器中启用模块。
2. 在作用域中勾选需要启用平板登录的应用，强行停止目标应用后重新打开。

---

## 常见问题与注意事项

- **避免重复注入**：从 LSPosed 切换至 Zygisk 时，请先在 LSPosed 中取消对应应用的勾选；双模式同时生效同一应用会导致行为异常或掉线。
- **QQ / TIM 风控说明**：Zygisk 模式下主流机型在 `preAppSpecialize` 完成属性覆盖后即刻卸载模块本体；而在 LSPosed 模式下，框架自身在进程内的注入痕迹无法通过模块代码消除，若触发风控建议改用 Zygisk 模式。
- **环境隐藏**：若目标应用存在 Root、挂载或管理器包名检测，请配合常规隐藏方案（如 Shamiko、Zygisk Assistant、HMA 等）使用。
- **问题反馈**：请先对照上述排查项确认无误后，前往 [GitHub Issues](https://github.com/ezta23x/I-Am-Pad-Ultra/issues) 按模板提交机型、ROM、模式与日志信息。

---

## 实现原理（面向开发者）

- **QQ / TIM 原生设备信息保持一致**：不修改 `Build.MODEL` 等硬件标识字段，也不触碰 `PadUtil` 与 `Pandora`。小米、华为、荣耀、三星、联想、vivo（带对应属性机型）及原生系统在 Zygisk（`preAppSpecialize`）与 LSPosed（`libimpad_cow.so`）下均通过进程内 `/dev/__properties__` 写时复制（COW）覆盖 `ro.build.characteristics` 等 4 项属性，确保 Native 与 Java 读取一致且零 `SystemProperties` ART Hook；Zygisk 模式下覆盖完成后立即 `dlclose` 卸载，OPPO / 一加 / 真我等机型自动回退至厂商系统特征接口。
- **微信 / 拼多多精准隔离与 `:push` 保活**：微信在 `TinkerApplication.createDelegate` 完成热补丁类加载后、微信启动任务执行前安装 Hook，通过调用栈识别将折叠屏判定严格限定在登录与协议初始化链路（含混淆认证类），同时放行 `com.tencent.mm:push` 后台推送重认证进程并采用无栈轻量拦截，跳过 `:appbrand*`、`:tools*` 等其余子进程；拼多多仅注入主进程。
- **方法签名缓存与版本隔离**：微信、钉钉、拼多多及政企客户端首次冷启动通过 `DexKit` 解析目标方法并缓存至应用 `code_cache/.oat_profile_meta`，后续冷启动免扫 DEX，并在宿主更新、Tinker 热补丁变动或模块升级后自动重建缓存。

---

## 从源码构建与发版规范

```bash
# 运行单元测试并构建 Debug / Release APK（含四架构原生库）
./gradlew testDebugUnitTest assembleDebug assembleRelease

# 使用签名配置构建 Release APK
./gradlew assembleRelease \
  -PreleaseStoreFile=/path/to/keystore.jks \
  -PreleaseStorePassword=<store-password> \
  -PreleaseKeyAlias=<key-alias> \
  -PreleaseKeyPassword=<key-password>
```

- Zygisk 原生模块架构与编译打包步骤见 [impad-zygisk/README.md](impad-zygisk/README.md)。
- **发版通道规范**：带后缀标签（如 `v*-pre.*`）仅发布为 GitHub **Pre-release** 测试包，不同步至 LSPosed 商店；验证稳定后的正式版本使用纯净版本号标签（如 `v1.5.4`）由 GitHub Actions 自动构建并双仓同步。

---

## 致谢与许可

参考与致谢：[Houvven/I-Am-Pad](https://github.com/Houvven/I-Am-Pad)、[SymonChu/I-Am-Pad](https://github.com/SymonChu/I-Am-Pad)、[NKU100/ImPad](https://github.com/NKU100/ImPad)、[roro2239/TabletHook](https://github.com/roro2239/TabletHook)。

本项目基于 [GPL-3.0](LICENSE) 协议开源。
