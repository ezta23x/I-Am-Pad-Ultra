[简体中文](README.md) | English

# I'm Pad Ultra

![License: GPL-3.0](https://img.shields.io/badge/License-GPL--3.0-blue.svg)
![Android API](https://img.shields.io/badge/API-27%2B-brightgreen.svg)
![Mode](https://img.shields.io/badge/Mode-Zygisk%20%7C%20LSPosed-orange.svg)
[![Release](https://img.shields.io/github/v/release/ezta23x/I-Am-Pad-Ultra?label=Release)](https://github.com/ezta23x/I-Am-Pad-Ultra/releases/latest)

Zygisk & LSPosed module to enable Pad / tablet multi-device login on Android phones for QQ, WeChat, TIM, WeCom, DingTalk, Xiaohongshu, and Pinduoduo while keeping native phone layouts and hardware identifiers intact.

---

## Overview

Many mobile apps restrict an account to a single phone while allowing a simultaneous tablet session. **I'm Pad Ultra** lets your Android phone sign in as a companion tablet so two phones can stay online in parallel with synced messages, while keeping phone UI layouts, screen density, and hardware identifiers untouched.

---

## Modes & Downloads

Both **Zygisk** and **LSPosed** builds share the same host adaptation logic and are available on [GitHub Releases](https://github.com/ezta23x/I-Am-Pad-Ultra/releases) and the [LSPosed Modules Repo](https://github.com/Xposed-Modules-Repo/io.github.ezta23x.impadultra/releases):

| Mode | Artifact | Environment | Notes |
| :--- | :--- | :--- | :--- |
| **Zygisk Mode** | `impad.ultra-zygisk-*.zip` | KernelSU / Magisk Zygisk | Standalone without Xposed framework; zero runtime residency for QQ / TIM on mainstream devices and zero overhead for unchecked apps |
| **LSPosed Mode** | `impad.ultra-*-release.apk` | Root + LSPosed / LSPatch | Convenient for existing LSPosed setups; zero method hooks for QQ / TIM on mainstream devices, though framework injection traces remain detectable and may still trigger risk control |

> **Do Not Double-Inject**: Either mode works standalone for all supported apps. **Never enable both Zygisk WebUI and LSPosed for the same app simultaneously.**

---

## Supported Apps

| App | Package Name | Tested Version | Behavior |
| :--- | :--- | :--- | :--- |
| **QQ** | `com.tencent.mobileqq` | `9.3.90` | Universal cross-brand tablet co-login while preserving native device info |
| **TIM** | `com.tencent.tim` | `4.1.0` | Universal cross-brand tablet co-login |
| **WeChat** | `com.tencent.mm` | `8.0.80` | Companion tablet login while keeping phone UI and background keep-alive |
| **WeCom** | `com.tencent.wework` | `5.0.13` | Enable tablet multi-device co-login |
| **DingTalk** | `com.alibaba.android.rimet` | `9.0.10` | Enable multi-device login |
| **Xiaohongshu** | `com.xingin.xhs` | `9.54.1` | Enable tablet multi-device login |
| **Pinduoduo** | `com.xunmeng.pinduoduo` | `8.34.0` | Main-process tablet login while keeping phone product feed layout |
| **Enterprise Clients** | `com.airchina.wecompro` / `com.zwfw.YueZhengYi` / `com.cscec.portal` / `cn.powerchina.pact` | — | Air China WeCom, YueZhengYi, CSCEC Portal, PowerChina Pact |

---

## Installation & Usage

### Zygisk Mode
1. Flash `impad.ultra-zygisk-*.zip` in KernelSU with ZygiskNext or ReZygisk, or in Magisk with Zygisk enabled, then reboot.
2. Only **QQ** is enabled by default. Open the module **WebUI** in KernelSU, toggle the apps you want, and tap **Save** to automatically force-stop updated apps.
3. Without WebUI, edit `/data/adb/modules/impad_ultra_zygisk/scope.conf`, one package name per line, then save and force-stop target apps.

### LSPosed Mode
1. Install `impad.ultra-*-release.apk` and enable the module in LSPosed Manager.
2. Select target apps in the module scope, force-stop them, and relaunch.

---

## Notes & Troubleshooting

- **Avoid Dual Injection**: Uncheck an app in LSPosed before enabling it in Zygisk WebUI; enabling both modes at once causes conflicts or unexpected logouts.
- **QQ / TIM Risk Control**: On mainstream devices in Zygisk mode, the module unloads itself immediately after applying property overrides, leaving zero runtime residency. In LSPosed mode, mainstream devices also run with zero method hooks, though framework-level traces cannot be hidden by the module itself; switch to Zygisk if risk control triggers.
- **Multi-Brand Compatibility**: Primary testing is performed on Xiaomi devices while other brands follow host detection paths; OPPO / OnePlus / realme devices rely on OEM feature-interface hooks and cannot achieve zero residency. Please report issues on other brands or custom ROMs with logs.
- **Environment Hiding**: Pair with standard hiding setups such as Shamiko, Zygisk Assistant, or HMA if target apps detect Root, mounts, or manager packages.
- **Reporting Issues**: Please submit device model, ROM, active mode, app version, and logs via [GitHub Issues](https://github.com/ezta23x/I-Am-Pad-Ultra/issues).

---

## How It Works

- **QQ / TIM**: Leaves `Build.MODEL` and other hardware identifiers untouched. On mainstream devices, both Zygisk and LSPosed modes apply process-local `/dev/__properties__` Copy-On-Write overrides for tablet detection properties so Native and Java reads match with zero method hooks; Zygisk unloads via `dlclose` immediately afterwards. OPPO / OnePlus / realme / EEBBK devices automatically use OEM system-API adapters.
- **WeChat / Pinduoduo**: WeChat installs hooks right after hot-patch class loading completes and before startup routines run, scoping foldable checks to login and protocol initialization call chains to preserve phone UI while adapting the `:push` process for reliable background reconnection and skipping unrelated subprocesses. Pinduoduo injects only its main process.
- **Signature Caching**: Hosts requiring obfuscation resolution scan target methods once via `DexKit` and persist descriptors in `code_cache`, skipping DEX scans on subsequent cold starts until host updates or hot-patches invalidate the cache.

---

## Building from Source

```bash
# Run unit tests and build Debug / Release APKs
./gradlew testDebugUnitTest assembleDebug assembleRelease

# Build signed Release APK
./gradlew assembleRelease \
  -PreleaseStoreFile=/path/to/keystore.jks \
  -PreleaseStorePassword=<store-password> \
  -PreleaseKeyAlias=<key-alias> \
  -PreleaseKeyPassword=<key-password>
```

See [impad-zygisk/README.md](impad-zygisk/README.md) for the native Zygisk module architecture and build steps.

---

## Credits & License

Inspired by and referencing: [Houvven/I-Am-Pad](https://github.com/Houvven/I-Am-Pad), [SymonChu/I-Am-Pad](https://github.com/SymonChu/I-Am-Pad), [NKU100/ImPad](https://github.com/NKU100/ImPad), and [roro2239/TabletHook](https://github.com/roro2239/TabletHook).

Licensed under [GPL-3.0](LICENSE).
