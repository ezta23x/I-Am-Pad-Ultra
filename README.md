# I'm Pad Ultra

[![License: GPL-3.0](https://img.shields.io/badge/License-GPL--3.0-blue.svg)](LICENSE)
[![Android API](https://img.shields.io/badge/API-27%2B-brightgreen.svg)](https://developer.android.com/about/versions/oreo/android-8.1)
[![Mode](https://img.shields.io/badge/Mode-Zygisk%20%7C%20LSPosed-orange.svg)](https://github.com/ezta23x/I-Am-Pad-Ultra/releases/latest)
[![Release](https://img.shields.io/github/v/release/ezta23x/I-Am-Pad-Ultra?label=Release)](https://github.com/ezta23x/I-Am-Pad-Ultra/releases/latest)

多数移动应用限制同一账号仅能在一台手机登录，但允许与一台平板同时在线。**I'm Pad Ultra** 让当前手机以平板协同端身份登录目标应用，实现两台手机同时在线与消息同步，同时保留手机端原有的界面布局与设备信息。

## 实现机制

- **QQ / TIM 原生设备信息保持一致**：仅在目标进程内覆盖平板判定所需的系统属性（`ro.build.characteristics` 等）或厂商特征接口，不修改 `Build.MODEL` 等硬件标识字段。小米、华为、荣耀、三星、联想、vivo（带对应属性机型）及原生系统在 Zygisk 与 LSPosed 模式下均采用进程内写时复制（COW）完成属性覆盖，零 `SystemProperties` ART Hook 且 Native / Java 属性读取一致；Zygisk 模式下在 `preAppSpecialize` 完成覆盖后立即 `dlclose` 卸载，运行期无驻留代码。OPPO / 一加 / 真我机型自动启用厂商系统特征接口适配。
- **微信 / 拼多多界面隔离与后台保活**：微信仅在登录、协议设备类型初始化调用链及 `:push` 后台推送重认证进程放行平板判定，保留聊天输入栏、屏幕密度、音视频通话等手机端原生排版，其余无关子进程（`:appbrand*`、`:tools*` 等）自动跳过；拼多多仅注入主进程，保持手机端商品流排版。
- **方法签名缓存**：微信、钉钉、拼多多及政企客户端首次启动解析方法签名后缓存至应用 `code_cache`，后续冷启动不加载 `DexKit`，并在应用更新或热补丁变更后自动重扫。

## 支持应用与适配基线

| 应用 | 包名 | 适配验证版本 | 说明 |
| :--- | :--- | :--- | :--- |
| **QQ** | `com.tencent.mobileqq` | `9.3.90` | 全品牌手机平板协同登录 |
| **TIM** | `com.tencent.tim` | `4.1.0` | 全品牌手机平板协同登录 |
| **微信** | `com.tencent.mm` | `8.0.80` | 作为平板同时登录，保持手机界面布局与后台保活 |
| **企业微信** | `com.tencent.wework` | `5.0.13` | 开启平板端多设备同时在线 |
| **钉钉** | `com.alibaba.android.rimet` | `9.0.10` | 开启多端同时登录 |
| **小红书** | `com.xingin.xhs` | `9.54.1` | 开启平板端多设备登录 |
| **拼多多** | `com.xunmeng.pinduoduo` | `8.34.0` | 主进程平板登录，保持手机端商品流排版 |
| **政企定制端** | `com.airchina.wecompro` / `com.zwfw.YueZhengYi` / `com.cscec.portal` / `cn.powerchina.pact` | — | 国航之翼、粤政易、中建门户、中电建平板协同登录 |

## 运行模式与下载

提供 **Zygisk** 与 **LSPosed** 两种安装形态，共用同一套宿主适配代码（[GitHub Releases](https://github.com/ezta23x/I-Am-Pad-Ultra/releases/latest) 与 [LSPosed 模块仓库](https://github.com/Xposed-Modules-Repo/io.github.ezta23x.impadultra/releases) 均同步提供两种产物）：

| 模式 | 产物 | 运行环境 | 适用说明 |
| :--- | :--- | :--- | :--- |
| **Zygisk 模式** | `impad.ultra-zygisk-*.zip` | KernelSU（ZygiskNext / ReZygisk）或 Magisk Zygisk | 免框架独立运行，主流机型下 QQ / TIM 零驻留且无框架注入痕迹，未勾选应用零占用 |
| **LSPosed 模式** | `impad.ultra-*-release.apk` | Root + LSPosed / LSPatch | 适合已部署 LSPosed 环境的用户；框架自身注入痕迹无法消除，用于 QQ / TIM 仍可能触发风控下线 |

两种模式均可独立运行全部支持应用；同一应用请勿同时在 Zygisk WebUI 与 LSPosed 中启用。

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
