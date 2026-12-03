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

提供 **Zygisk** 与 **LSPosed** 两种安装形态，共用同一套宿主适配代码，可在 [GitHub Releases](https://github.com/ezta23x/I-Am-Pad-Ultra/releases/latest) 或 [LSPosed 模块仓库](https://github.com/Xposed-Modules-Repo/io.github.ezta23x.impadultra/releases) 下载对应安装包：

| 模式 | 下载产物 | 运行环境 | 适用说明 |
| :--- | :--- | :--- | :--- |
| **Zygisk 模式** | `impad.ultra-zygisk-*.zip` | KernelSU（ZygiskNext / ReZygisk）或 Magisk Zygisk | 免框架独立运行，主流机型下 QQ / TIM 零驻留且无框架注入痕迹，未勾选应用零占用 |
| **LSPosed 模式** | `impad.ultra-*-release.apk` | Root + LSPosed / LSPatch | 适合已部署 LSPosed 环境的用户；框架自身注入痕迹无法消除，用于 QQ / TIM 仍可能因风控触发下线 |

> **切勿双开**：两种模式均可单独运行全部支持应用；**同一应用请勿同时在 Zygisk WebUI 与 LSPosed 中启用**。

---

## 支持应用与适配基线

| 应用 | 包名 | 适配验证版本 | 说明 |
| :--- | :--- | :--- | :--- |
| **QQ** | `com.tencent.mobileqq` | `9.3.90` | 全品牌手机平板协同登录，保留原生机型信息 |
| **TIM** | `com.tencent.tim` | `4.1.0` | 全品牌手机平板协同登录 |
| **微信** | `com.tencent.mm` | `8.0.80` | 作为平板同时登录，保留手机端 UI 与后台保活 |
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
- **QQ / TIM 风控说明**：Zygisk 模式下主流机型完成属性覆盖后即刻卸载模块本体，进程内零驻留；而在 LSPosed 模式下，框架自身在进程内的注入痕迹无法消除，若触发风控建议改用 Zygisk 模式。
- **环境隐藏**：若目标应用存在 Root、挂载或管理器包名检测，请配合常规隐藏方案（如 Shamiko、Zygisk Assistant、HMA 等）使用。
- **问题反馈**：请先对照上述排查项确认无误后，前往 [GitHub Issues](https://github.com/ezta23x/I-Am-Pad-Ultra/issues) 按模板提交机型、ROM、模式与日志信息。

---

## 实现原理

- **QQ / TIM**：不修改 `Build.MODEL` 等硬件标识字段；主流机型在 Zygisk 与 LSPosed 下均采用进程内 `/dev/__properties__` 写时复制（COW）覆盖平板判定属性，保证 Native 与 Java 层读取一致且零 `SystemProperties` Hook（Zygisk 模式下覆盖完成后即刻 `dlclose` 卸载），OPPO / 一加 / 真我等机型自动使用厂商系统特征接口。
- **微信 / 拼多多**：微信在热补丁类加载完成、业务启动任务执行前安装 Hook，通过调用栈将折叠屏判定限定在登录与协议初始化链路以保留手机原生 UI，并同步适配 `:push` 进程保障后台重连与自动认证稳定，跳过无关子进程；拼多多仅注入主进程。
- **签名缓存**：需要解析混淆方法的宿主首次冷启动通过 `DexKit` 定位并缓存至应用 `code_cache`，后续冷启动免扫 DEX，并在宿主更新或热补丁变化时自动重建。

---

## 构建

```bash
# 运行单元测试并构建 Debug / Release APK
./gradlew testDebugUnitTest assembleDebug assembleRelease

# 使用签名配置构建 Release APK
./gradlew assembleRelease \
  -PreleaseStoreFile=/path/to/keystore.jks \
  -PreleaseStorePassword=<store-password> \
  -PreleaseKeyAlias=<key-alias> \
  -PreleaseKeyPassword=<key-password>
```

Zygisk 原生模块架构与编译打包步骤见 [impad-zygisk/README.md](impad-zygisk/README.md)。

---

## 致谢与许可

参考与致谢：[Houvven/I-Am-Pad](https://github.com/Houvven/I-Am-Pad)、[SymonChu/I-Am-Pad](https://github.com/SymonChu/I-Am-Pad)、[NKU100/ImPad](https://github.com/NKU100/ImPad)、[roro2239/TabletHook](https://github.com/roro2239/TabletHook)。

本项目基于 [GPL-3.0](LICENSE) 协议开源。
