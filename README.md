# I'm Pad Ultra

[![License: GPL-3.0](https://img.shields.io/badge/License-GPL--3.0-blue.svg)](LICENSE)
[![Android API](https://img.shields.io/badge/API-27%2B-brightgreen.svg)](https://developer.android.com/about/versions/oreo/android-8.1)
[![Mode](https://img.shields.io/badge/Mode-Zygisk%20%7C%20LSPosed-orange.svg)](https://github.com/ezta23x/I-Am-Pad-Ultra/releases/latest)
[![Release](https://img.shields.io/github/v/release/ezta23x/I-Am-Pad-Ultra?label=Release)](https://github.com/ezta23x/I-Am-Pad-Ultra/releases/latest)

多数移动应用限制同一账号仅能在一台手机登录，但允许与一台平板同时在线。**I'm Pad Ultra** 让当前手机以平板协同端身份登录目标应用，实现两台手机同时在线与消息同步，同时保留手机端原有的界面布局与设备信息。

## 实现机制

- **QQ / TIM 原生设备信息保持一致**：仅在目标进程内覆盖平板判定所需的系统属性（`ro.build.characteristics` 等）或厂商特征接口，不修改 `Build.MODEL` 等硬件标识字段。在 Zygisk 模式下，小米、华为、荣耀、三星、联想、vivo（带对应属性机型）及原生系统在进程孵化阶段通过写时复制（COW）完成属性覆盖后即刻 `dlclose` 卸载模块，运行期无驻留代码与 ART Hook；OPPO / 一加 / 真我机型自动回退至系统特征接口适配。
- **微信 / 拼多多界面隔离**：仅在登录与协议初始化调用链放行平板判定，聊天输入栏、屏幕密度、音视频通话及拼多多商品流均维持手机端原生排版。Zygisk 模式下非主进程直接跳过卸载。
- **方法签名缓存**：微信、钉钉、拼多多及政企客户端首次启动解析方法签名后缓存至应用 `code_cache`，后续冷启动不加载 `DexKit`，并在应用更新或热补丁变更后自动重扫。

## 支持应用与适配基线

| 应用 | 包名 | 适配验证版本 | 说明 |
| :--- | :--- | :--- | :--- |
| **QQ** | `com.tencent.mobileqq` | `9.3.90` | 全品牌手机平板协同登录（推荐 Zygisk 模式） |
| **TIM** | `com.tencent.tim` | `4.1.0` | 全品牌手机平板协同登录（推荐 Zygisk 模式） |
| **微信** | `com.tencent.mm` | `8.0.80` | 作为平板同时登录，保持手机界面布局 |
| **企业微信** | `com.tencent.wework` | `5.0.13` | 开启平板端多设备同时在线 |
| **钉钉** | `com.alibaba.android.rimet` | `9.0.10` | 开启多端同时登录 |
| **小红书** | `com.xingin.xhs` | `9.54.1` | 开启平板端多设备登录 |
| **拼多多** | `com.xunmeng.pinduoduo` | `8.34.0` | 主进程平板登录，保持手机端商品流排版 |
| **政企定制端** | `com.airchina.wecompro` / `com.zwfw.YueZhengYi` / `com.cscec.portal` / `cn.powerchina.pact` | — | 国航之翼、粤政易、中建门户、中电建平板协同登录 |

## 运行模式与下载

提供 **Zygisk** 与 **LSPosed** 两种安装形态，共用同一套宿主适配代码：

| 模式 | 产物 | 运行环境 | 适用说明 |
| :--- | :--- | :--- | :--- |
| **Zygisk 模式（推荐）** | [`impad.ultra-zygisk-*.zip`](https://github.com/ezta23x/I-Am-Pad-Ultra/releases/latest) | KernelSU（ZygiskNext / ReZygisk）或 Magisk Zygisk | 免 Xposed 框架独立运行，支持 KernelSU WebUI 勾选应用；**QQ / TIM 用户建议使用此模式** |
| **LSPosed 模式** | [`impad.ultra-*-release.apk`](https://github.com/ezta23x/I-Am-Pad-Ultra/releases/latest) · [LSPosed 模块仓库](https://github.com/Xposed-Modules-Repo/io.github.ezta23x.impadultra/releases) | Root + LSPosed / LSPatch | 在 LSPosed 管理器中按需勾选目标应用；因框架自身驻留特征无法由模块消除，不建议用于 QQ / TIM |

**Zygisk 模式**：免框架独立运行，主流机型下 QQ / TIM 无模块驻留，未勾选应用零占用；微信等其余应用的稳定性略逊于 LSPosed。

**LSPosed 模式**：微信等应用运行更稳定、占用更低；需安装框架且其注入痕迹无法消除，用于 QQ / TIM 可能因风控被强制下线。

**推荐方案**：两种模式均可单独使用；最佳组合为 QQ / TIM 用 Zygisk、其余用 LSPosed，切勿对同一应用同时启用。

## 使用方法

### Zygisk 模式
1. 在 KernelSU（需安装 ZygiskNext 或 ReZygisk）或 Magisk（需开启 Zygisk）中刷入 `impad.ultra-zygisk-*.zip` 并重启手机。
2. 默认仅启用 **QQ**。如需启用其他应用，在 KernelSU 模块列表打开本模块的 **WebUI**，勾选应用后点击 **「保存」** 即可自动停止对应应用使其生效。
3. 无 WebUI 环境可直接编辑 `/data/adb/modules/impad_ultra_zygisk/scope.conf`（每行一个包名），保存后强行停止目标应用即可生效。

### LSPosed 模式
1. 安装 `impad.ultra-*-release.apk` 并在 LSPosed 管理器中启用模块。
2. 勾选需要启用平板登录的应用，强行停止目标应用后重新打开。

## 注意事项

- **避免重复注入**：同一应用请勿同时在 Zygisk WebUI 与 LSPosed 中启用；从 LSPosed 切换至 Zygisk 时请先取消 LSPosed 中的对应勾选。
- **环境隐藏**：若目标应用包含常规 Root 或模块环境检测，请配合日常隐藏方案（如 Shamiko、Zygisk Assistant、HMA 等）使用。

## 构建

```bash
# 运行单元测试并构建 APK
./gradlew testDebugUnitTest assembleDebug assembleRelease

# 使用签名配置构建 Release APK
./gradlew assembleRelease \
  -PreleaseStoreFile=/path/to/keystore.jks \
  -PreleaseStorePassword=<store-password> \
  -PreleaseKeyAlias=<key-alias> \
  -PreleaseKeyPassword=<key-password>
```

Zygisk 原生模块架构与编译打包步骤见 [impad-zygisk/README.md](impad-zygisk/README.md)。

## 致谢与许可

参考与致谢：[Houvven/I-Am-Pad](https://github.com/Houvven/I-Am-Pad)、[SymonChu/I-Am-Pad](https://github.com/SymonChu/I-Am-Pad)、[NKU100/ImPad](https://github.com/NKU100/ImPad)、[roro2239/TabletHook](https://github.com/roro2239/TabletHook)。

本项目基于 [GPL-3.0](LICENSE) 协议开源。
