[简体中文](README.md) | [English](README_EN.md)

# I'm Pad Ultra

[![License: GPL-3.0](https://img.shields.io/badge/License-GPL--3.0-blue.svg)](LICENSE)
[![Android API](https://img.shields.io/badge/API-27%2B-brightgreen.svg)](https://developer.android.com/about/versions/oreo/android-8.1)
[![Mode](https://img.shields.io/badge/Mode-Zygisk%20%7C%20LSPosed-orange.svg)](https://github.com/ezta23x/I-Am-Pad-Ultra/releases/latest)
[![Release](https://img.shields.io/github/v/release/ezta23x/I-Am-Pad-Ultra?label=Release)](https://github.com/ezta23x/I-Am-Pad-Ultra/releases/latest)

Zygisk & LSPosed module to enable Pad / tablet multi-device login on Android phones for QQ, WeChat, TIM, WeCom, DingTalk, Xiaohongshu, and Pinduoduo while keeping native phone layouts and hardware identifiers intact.

---

## Overview

Many mobile apps restrict an account to a single phone while allowing a simultaneous tablet session. **I'm Pad Ultra** lets your Android phone sign in as a companion tablet so two phones can stay online in parallel with synced messages, while keeping phone UI layouts, screen density, and hardware identifiers untouched.

---

## Modes & Downloads

Both **Zygisk** and **LSPosed** builds share the same host adaptation logic and are published to both [GitHub Releases](https://github.com/ezta23x/I-Am-Pad-Ultra/releases/latest) and the [LSPosed Modules Repo](https://github.com/Xposed-Modules-Repo/io.github.ezta23x.impadultra/releases). The APK ships native libraries for all 4 ABIs (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`).

| Mode | Artifact | Environment | Notes |
| :--- | :--- | :--- | :--- |
| **Zygisk Mode** | `impad.ultra-zygisk-*.zip` | KernelSU (ZygiskNext / ReZygisk) or Magisk Zygisk | Standalone without Xposed framework; zero runtime residency for QQ / TIM on mainstream devices and zero overhead for unchecked apps |
| **LSPosed Mode** | `impad.ultra-*-release.apk` | Root + LSPosed / LSPatch | Convenient for existing LSPosed setups; framework injection traces remain detectable and may still trigger risk control on QQ / TIM |

> **Do Not Double-Inject**: Either mode works standalone for all supported apps. **Never enable both Zygisk WebUI and LSPosed for the same app simultaneously.**

---

## Supported Apps

| App | Package Name | Tested Version | Behavior |
| :--- | :--- | :--- | :--- |
| **QQ** | `com.tencent.mobileqq` | `9.3.90` | Universal cross-brand tablet co-login without modifying `Build.MODEL` or `Pandora` |
| **TIM** | `com.tencent.tim` | `4.1.0` | Universal cross-brand tablet co-login |
| **WeChat** | `com.tencent.mm` | `8.0.80` | Companion tablet login while keeping phone UI and `:push` background keep-alive |
| **WeCom** | `com.tencent.wework` | `5.0.13` | Enable tablet multi-device co-login |
| **DingTalk** | `com.alibaba.android.rimet` | `9.0.10` | Enable multi-device login |
| **Xiaohongshu** | `com.xingin.xhs` | `9.54.1` | Enable tablet multi-device login |
| **Pinduoduo** | `com.xunmeng.pinduoduo` | `8.34.0` | Main-process tablet login while keeping phone product feed layout |
| **Enterprise Clients** | `com.airchina.wecompro` / `com.zwfw.YueZhengYi` / `com.cscec.portal` / `cn.powerchina.pact` | — | Air China WeCom, YueZhengYi, CSCEC Portal, PowerChina Pact |

---

## Installation & Usage

### Zygisk Mode
1. Flash `impad.ultra-zygisk-*.zip` in KernelSU (with ZygiskNext or ReZygisk) or Magisk (with Zygisk enabled) and reboot.
2. Only **QQ** is enabled by default. Open the module **WebUI** in KernelSU, toggle the apps you want, and tap **Save** (`保存`) to automatically force-stop updated apps.
3. Without WebUI, edit `/data/adb/modules/impad_ultra_zygisk/scope.conf` (one package name per line), save, and force-stop target apps.

### LSPosed Mode
1. Install `impad.ultra-*-release.apk` and enable the module in LSPosed Manager.
2. Select target apps in the module scope, force-stop them, and relaunch.

---

## Notes & Troubleshooting

- **Avoid Dual Injection**: Uncheck an app in LSPosed before enabling it in Zygisk WebUI; enabling both modes at once causes conflicts or unexpected logouts.
- **QQ / TIM Risk Control**: On mainstream devices in Zygisk mode, the module writes process-local COW properties in `preAppSpecialize` and immediately calls `dlclose` to unload itself. In LSPosed mode, framework-level runtime traces cannot be hidden by the module itself, so Zygisk mode is recommended for QQ / TIM.
- **Environment Hiding**: Pair with standard hiding setups (e.g., Shamiko, Zygisk Assistant, HMA) if target apps detect Root, mounts, or manager packages.
- **Reporting Issues**: Please submit device model, ROM, active mode, app version, and logs via [GitHub Issues](https://github.com/ezta23x/I-Am-Pad-Ultra/issues).

---

## How It Works (For Developers)

- **Native Device Identity Consistency (QQ / TIM)**: Leaves `Build.MODEL`, `PadUtil`, and `Pandora` untouched. On Xiaomi, Huawei, Honor, Samsung, Lenovo, vivo (with matching props), and AOSP, both Zygisk (`preAppSpecialize`) and LSPosed (`libimpad_cow.so`) apply per-process `/dev/__properties__` Copy-On-Write overrides across 4 target properties so Native and Java reads match with zero `SystemProperties` ART hooks (Zygisk additionally unloads via `dlclose`). OPPO / OnePlus / realme / EEBBK devices automatically use OEM system-API feature adapters.
- **UI Isolation & WeChat `:push` Keep-Alive**: WeChat hooks install right after Tinker loads patch DEXes (`createDelegate`) and before startup routines run. Call-stack inspection restricts foldable spoofing strictly to auth/protocol call chains (including obfuscated manual-auth classes), while `com.tencent.mm:push` uses a lightweight stack-free hook and unrelated subprocesses (`:appbrand*`, `:tools*`, etc.) are skipped/unloaded. Pinduoduo injects only its main process.
- **DexKit Signature Caching**: WeChat, DingTalk, Pinduoduo, and custom WeCom clients resolve target methods on first cold start and cache descriptors to `code_cache/.oat_profile_meta`, skipping DexKit on subsequent launches until host updates, Tinker hot-patches, or module upgrades invalidate the fingerprint.

---

## Building from Source & Release Policy

```bash
# Run unit tests and build Debug / Release APKs (all 4 ABIs)
./gradlew testDebugUnitTest assembleDebug assembleRelease

# Build signed Release APK
./gradlew assembleRelease \
  -PreleaseStoreFile=/path/to/keystore.jks \
  -PreleaseStorePassword=<store-password> \
  -PreleaseKeyAlias=<key-alias> \
  -PreleaseKeyPassword=<key-password>
```

- See [impad-zygisk/README.md](impad-zygisk/README.md) for the native Zygisk module architecture and build steps.
- **Release Channels**: Hyphenated tags (`v*-pre.*`) publish as GitHub **Pre-releases** without syncing to the LSPosed repo; verified stable releases use clean SemVer tags (`vX.Y.Z`) and are built and synced automatically via GitHub Actions.

---

## Credits & License

Inspired by and referencing: [Houvven/I-Am-Pad](https://github.com/Houvven/I-Am-Pad), [SymonChu/I-Am-Pad](https://github.com/SymonChu/I-Am-Pad), [NKU100/ImPad](https://github.com/NKU100/ImPad), and [roro2239/TabletHook](https://github.com/roro2239/TabletHook).

Licensed under [GPL-3.0](LICENSE).
