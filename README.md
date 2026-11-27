# I-Am-Pad Ultra

在手机上实现平板登录的 Xposed / LSPosed 模块（支持多应用平板模式/多端登录）。

本项目基于 [SymonChu/I-Am-Pad](https://github.com/SymonChu/I-Am-Pad)（原上游为 [Houvven/I-Am-Pad](https://github.com/Houvven/I-Am-Pad)）二次开发[span_4](start_span)[span_4](end_span)，并参考 [NKU100/ImPad](https://github.com/NKU100/ImPad)（1.1.3）的实现思路修复了 **QQ 频繁风控掉线** 的问题[span_5](start_span)[span_5](end_span)[span_6](start_span)[span_6](end_span)。

## ✨ 核心改进与亮点

- **修复 QQ 频繁掉线（参考 NKU100/ImPad 1.1.3）**：移除此前对 QQ 强行修改机型/系统属性、清理缓存杀进程及粗暴拦截 `PadUtil` 的方案[span_7](start_span)[span_7](end_span)[span_8](start_span)[span_8](end_span)；改为仅针对 `com.tencent.mobileqq:MSF` 进程，在 `QFixApplicationImplProxy.attachBaseContext` 获取真实业务 `ClassLoader` 后，定位返回 `TABLET` 枚举的静态方法并锁定返回值[span_9](start_span)[span_9](end_span)[span_10](start_span)[span_10](end_span)[span_11](start_span)[span_11](end_span)[span_12](start_span)[span_12](end_span)。
- **保留多应用支持**：延续 `SymonChu/I-Am-Pad` 的多宿主适配，支持微信、QQ、TIM、企业微信、钉钉、小红书、拼多多及部分定制企微客户端[span_13](start_span)[span_13](end_span)。

## 📱 支持应用

- **QQ**（`com.tencent.mobileqq`）：仅 `:MSF` 进程注入并锁定 `TABLET` 枚举，降低风控掉线概率[span_14](start_span)[span_14](end_span)[span_15](start_span)[span_15](end_span)[span_16](start_span)[span_16](end_span)
- **TIM**（`com.tencent.tim`）[span_17](start_span)[span_17](end_span)
- **微信**（`com.tencent.mm`）[span_18](start_span)[span_18](end_span)
- **企业微信**（`com.tencent.wework`）[span_19](start_span)[span_19](end_span)
- **钉钉**（`com.alibaba.android.rimet`）[span_20](start_span)[span_20](end_span)
- **小红书**（`com.xingin.xhs`）[span_21](start_span)[span_21](end_span)
- **拼多多**（`com.xunmeng.pinduoduo`）[span_22](start_span)[span_22](end_span)
- **部分定制企微客户端**（国航之翼、粤政易、中电建、中建）[span_23](start_span)[span_23](end_span)

## 📦 安装与使用

1. 确保手机已 Root 并安装 **LSPosed** 框架。
2. 在本仓库 [Releases](../../releases) 页面下载最新版本的 `.apk` 安装包并安装。
3. 打开 **LSPosed 管理器** → 进入 **模块** → 启用本模块。
4. 勾选需要开启平板模式的应用作用域，**强行停止**对应应用后重新打开即可生效。

> ⚠️ 注意：请勿与其他同类平板模式模块同时勾选同一应用，以免发生 Hook 冲突。

## 🙏 致谢与声明

- 感谢 **[SymonChu/I-Am-Pad](https://github.com/SymonChu/I-Am-Pad)** 提供的项目底座与多应用适配支持[span_24](start_span)[span_24](end_span)[span_25](start_span)[span_25](end_span)。
- 感谢 **[Houvven/I-Am-Pad](https://github.com/Houvven/I-Am-Pad)** 提供的早期核心架构[span_26](start_span)[span_26](end_span)。
- 感谢 **[NKU100/ImPad](https://github.com/NKU100/ImPad)** 在 QQ 进程隔离与设备枚举判定上的思路参考[span_27](start_span)[span_27](end_span)[span_28](start_span)[span_28](end_span)[span_29](start_span)[span_29](end_span)[span_30](start_span)[span_30](end_span)[span_31](start_span)[span_31](end_span)。

本项目采用 **GPL-3.0** 开源协议，仅供学习与技术交流使用，请遵守相关软件的用户协议。
