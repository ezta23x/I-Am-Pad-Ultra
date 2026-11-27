# I'm Pad Ultra

在手机上实现平板登录的 Xposed / LSPosed 模块（支持多应用平板模式/多端登录）。

本项目基于 [SymonChu/I-Am-Pad](https://github.com/SymonChu/I-Am-Pad)（原上游为 [Houvven/I-Am-Pad](https://github.com/Houvven/I-Am-Pad)）二次开发，并参考 [NKU100/ImPad](https://github.com/NKU100/ImPad)（1.1.3）的实现思路修复了 **QQ 频繁风控掉线** 的问题。

## ✨ 核心改进与亮点

- **修复 QQ 频繁掉线（参考 NKU100/ImPad 1.1.3）**：仅针对 `com.tencent.mobileqq:MSF` 进程，在 `QFixApplicationImplProxy.attachBaseContext` 获取真实业务 `ClassLoader` 后，定位返回 `TABLET` 枚举的静态方法并锁定返回值，避免强改机型/系统属性及主进程干扰带来的风控掉线。
- **保留多应用支持**：延续 `SymonChu/I-Am-Pad` 的多宿主适配，支持微信、QQ、TIM、企业微信、钉钉、小红书、拼多多及部分定制企微客户端。

## 📱 支持应用

- **QQ**（`com.tencent.mobileqq`）：仅 `:MSF` 进程注入并锁定 `TABLET` 枚举，降低风控掉线概率
- **TIM**（`com.tencent.tim`）
- **微信**（`com.tencent.mm`）
- **企业微信**（`com.tencent.wework`）
- **钉钉**（`com.alibaba.android.rimet`）
- **小红书**（`com.xingin.xhs`）
- **拼多多**（`com.xunmeng.pinduoduo`）
- **部分定制企微客户端**（国航之翼、粤政易、中电建、中建）

## 📦 安装与使用

1. 确保手机已 Root 并安装 **LSPosed** 框架。
2. 在本仓库 [Releases](../../releases) 页面下载最新版本的 `.apk` 安装包并安装。
3. 打开 **LSPosed 管理器** → 进入 **模块** → 启用本模块。
4. 勾选需要开启平板模式的应用作用域，**强行停止**对应应用后重新打开即可生效。

> ⚠️ 注意：请勿与其他同类平板模式模块同时勾选同一应用，以免发生 Hook 冲突。

## 🙏 致谢与声明

- 感谢 **[SymonChu/I-Am-Pad](https://github.com/SymonChu/I-Am-Pad)** 提供的项目底座与多应用适配支持。
- 感谢 **[Houvven/I-Am-Pad](https://github.com/Houvven/I-Am-Pad)** 提供的早期核心架构。
- 感谢 **[NKU100/ImPad](https://github.com/NKU100/ImPad)** 在 QQ 进程隔离与设备枚举判定上的思路参考。

本项目采用 **GPL-3.0** 开源协议，仅供学习与技术交流使用，请遵守相关软件的用户协议。
