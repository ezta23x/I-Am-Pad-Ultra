简体中文 | [English](https://github.com/yocolus/I-Am-Pad-Ultra/blob/master/README_EN.md)

# I'm Pad Ultra

![License: GPL-3.0](https://img.shields.io/badge/License-GPL--3.0-blue.svg)
![Android API](https://img.shields.io/badge/API-27%2B-brightgreen.svg)
![Mode](https://img.shields.io/badge/Mode-Zygisk%20%7C%20LSPosed-orange.svg)
[![Release](https://img.shields.io/github/v/release/yocolus/I-Am-Pad-Ultra?label=Release)](https://github.com/yocolus/I-Am-Pad-Ultra/releases/latest)

**Android Zygisk & LSPosed 平板多端协同登录模块** · Enable Pad / tablet multi-device co-login on Android phones for QQ, WeChat, TIM, WeCom, DingTalk, Xiaohongshu, and Pinduoduo while keeping native phone UI and hardware identity.

---

## 项目简介

多数移动应用限制同一账号仅能在一台手机登录，但允许与一台平板同时在线。**I'm Pad Ultra** 让当前手机以平板协同端身份登录目标应用，实现两台手机同时在线与消息同步，同时保留手机端原生界面排版、屏幕密度与设备硬件标识。

## I'm Pad Ultra 的特点

- **全线不改机型**：全部支持应用均不伪装 `Build.MODEL` 等机型参数，保留真机硬件标识与原生手机排版。
- **免框架双模式**：一套代码同时提供 Zygisk 独立版与 LSPosed 版；Zygisk 版纯内存加载无文件落地，主流机型 QQ / TIM 写时复制覆盖后即刻卸载、零 Hook 零驻留。
- **覆盖全、支持分身**：原生支持 12 款主流及政企应用与多开分身；Zygisk 首次刷入自动启用已安装的兼容应用与系统分身，WebUI 支持全应用搜索、按用户空间独立开关分身以及一键复制诊断日志。
- **精准省电**：微信按调用栈限定判定并同步保活 `:push` 进程、跳过无关子进程；混淆方法经 `DexKit` 解析后自动缓存至 `code_cache`，后续冷启动免扫 DEX。

---

## 运行模式与下载

可在 [GitHub Releases](https://github.com/yocolus/I-Am-Pad-Ultra/releases) 或 [LSPosed 模块仓库](https://github.com/Xposed-Modules-Repo/io.github.ezta23x.impadultra/releases) 下载对应构建产物：

| 模式 | 下载产物 | 运行环境 | 适用说明 |
| :--- | :--- | :--- | :--- |
| **Zygisk 模式** | `impad.ultra-zygisk-*.zip` | KernelSU / Magisk Zygisk | 独立运行，无需安装 Xposed 框架，未启用应用直接卸载放行 |
| **LSPosed 模式** | `impad.ultra-*-release.apk` | Root + LSPosed / LSPatch | 适合已部署 LSPosed 的设备，方便按需管理作用域 |

> **切勿双开**：两种模式均可单独运行全部支持应用；**同一应用请勿同时在 Zygisk WebUI 与 LSPosed 中启用**。

---

## 支持应用与适配基线

| 应用 | 包名 | 适配验证版本 | 说明 |
| :--- | :--- | :--- | :--- |
| **QQ** | `com.tencent.mobileqq` | `9.3.90` | 全品牌手机平板协同登录，保留原生机型信息 |
| **TIM** | `com.tencent.tim` | `4.1.0` | 全品牌手机平板协同登录 |
| **微信** | `com.tencent.mm` | `8.0.80` | 作为平板同时登录，保留手机端 UI 与后台保活 |
| **企业微信** | `com.tencent.wework` | `5.0.13` | 开启平板端多设备同时在线 |
| **钉钉** | `com.alibaba.android.rimet` / `com.alibaba.dingtalk.global` | `9.0.10` / `9.0.110` | 国内版与国际版（DingTalk）均支持作为平板同时登录 |
| **小红书** | `com.xingin.xhs` | `9.54.1` | 开启平板端多设备登录，保留手机端排版体验 |
| **拼多多** | `com.xunmeng.pinduoduo` | `8.34.0` | 主进程平板登录，保持手机端商品流排版 |
| **政企定制端** | `com.airchina.wecompro` / `com.zwfw.YueZhengYi` / `com.cscec.portal` / `cn.powerchina.pact` | — | 国航之翼、粤政易、中建门户、中电建平板协同登录 |

---

## 安装与使用

### Zygisk 模式
1. 在 KernelSU 搭配 ZygiskNext 或 ReZygisk，或在已开启 Zygisk 的 Magisk 中刷入 `impad.ultra-zygisk-*.zip` 并重启手机。
2. 首次刷入会自动识别并启用本机已安装的兼容应用与系统分身；升级刷入会保留既有作用域配置。如需增删应用，请在 KernelSU 模块列表打开 **WebUI**，搜索或按用户空间独立勾选目标应用与分身并点击 **「保存」**。
3. 无 WebUI 环境可直接编辑 `/data/adb/modules/impad_ultra_zygisk/scope.conf`，每行填写一个包名（或使用 `包名@用户ID` 精确控制主空间/双开分身，如 `com.tencent.mm@0`、`com.tencent.mm@999`），保存后强行停止目标应用即可生效。

### LSPosed 模式
1. 安装 `impad.ultra-*-release.apk` 并在 LSPosed 管理器中启用模块。
2. 在作用域中勾选需要启用平板登录的应用，强行停止目标应用后重新打开。

---

## 常见问题与注意事项

- **避免重复注入**：从 LSPosed 切换至 Zygisk 时，请先在 LSPosed 中取消对应应用的勾选；双模式同时生效同一应用会导致冲突或掉线。
- **框架注入痕迹**：LSPosed 模式下主流机型 QQ / TIM 同样走零方法 Hook 路径，但框架自身注入痕迹无法由模块消除；对风控敏感的场景建议改用 Zygisk 模式。
- **多品牌兼容性说明**：当前主要基于小米真机实测验证，OPPO / 一加 / 真我等需挂钩厂商系统特征接口的机型无法做到进程零驻留，不同品牌或第三方 ROM 如遇问题欢迎附日志反馈。
- **环境隐藏**：若目标应用存在 Root、挂载或管理器包名检测，请配合 Shamiko、Zygisk Assistant、HMA 等常规隐藏方案使用。
- **问题反馈**：请先对照上述排查项确认无误后，前往 [GitHub Issues](https://github.com/yocolus/I-Am-Pad-Ultra/issues) 按模板提交机型、ROM、模式与日志信息（Zygisk 模式可在 WebUI 点击 **「复制诊断信息」** 一键收集）。

---

## 实现原理

- **QQ / TIM**：主流机型通过进程内 `/dev/__properties__` 写时复制覆盖平板判定属性，保证 Native 与 Java 层读取一致且零方法 Hook；OPPO / 一加 / 真我等机型自动适配厂商系统特征接口。
- **微信 / 小红书 / 拼多多**：微信在热补丁类加载完成、业务启动任务执行前安装 Hook，按调用栈限定登录与认证链路并保活 `:push` 进程；小红书覆盖本地设备类型与云端类型回调；拼多多仅注入主进程。
- **签名缓存**：需要解析混淆方法的宿主首次冷启动通过 `DexKit` 定位并缓存至应用 `code_cache`，宿主更新或热补丁变化时自动重建。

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

Zygisk 原生模块架构与编译打包步骤见 [impad-zygisk/README.md](https://github.com/yocolus/I-Am-Pad-Ultra/blob/master/impad-zygisk/README.md)。

---

## 致谢与许可

参考与致谢：[Houvven/I-Am-Pad](https://github.com/Houvven/I-Am-Pad)、[SymonChu/I-Am-Pad](https://github.com/SymonChu/I-Am-Pad)、[NKU100/ImPad](https://github.com/NKU100/ImPad)、[roro2239/TabletHook](https://github.com/roro2239/TabletHook)、[rkdawn/SimPad](https://github.com/rkdawn/SimPad)。

本项目的重构、逆向分析与适配优化借助了 Vibe Coding 辅助开发。

本项目基于 [GPL-3.0](https://github.com/yocolus/I-Am-Pad-Ultra/blob/master/LICENSE) 协议开源。
