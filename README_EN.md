[简体中文](README.md) | English

# I'm Pad Ultra

![License: GPL-3.0](https://img.shields.io/badge/License-GPL--3.0-blue.svg)
![Android API](https://img.shields.io/badge/API-27%2B-brightgreen.svg)
![Mode](https://img.shields.io/badge/Mode-Zygisk%20%7C%20LSPosed-orange.svg)
[![Release](https://img.shields.io/github/v/release/yocolus/I-Am-Pad-Ultra?label=Release)](https://github.com/yocolus/I-Am-Pad-Ultra/releases/latest)

Zygisk & LSPosed module to enable Pad / tablet multi-device login on Android phones for QQ, WeChat, TIM, WeCom, DingTalk, Xiaohongshu, and Pinduoduo while keeping native phone layouts and hardware identifiers intact.

---

## Overview

Many mobile apps restrict an account to a single phone while allowing a simultaneous tablet session. **I'm Pad Ultra** lets your Android phone sign in as a companion tablet so two phones can stay online in parallel with synced messages, while keeping phone UI layouts, screen density, and hardware identifiers untouched.

## Key Features

- **Zero Device-Model Spoofing**: All 12 supported apps keep real `Build.MODEL` and hardware identifiers untouched alongside native phone UI layouts.
- **Frameworkless Dual-Mode**: A single codebase powers both standalone Zygisk and LSPosed builds; Zygisk loads purely from memory without writing `.dex`/`.so` files to host directories and unloads immediately via `dlclose` for QQ / TIM on mainstream devices.
- **Broad Coverage & App Clones**: Supports 12 mainstream and enterprise apps plus multi-instance clones; Zygisk first-install auto-enables installed compatible apps and clones, with search and clone management in KernelSU WebUI.
- **Targeted & Power-Efficient**: WeChat restricts foldable spoofing by call stack, keeps `:push` stable, and skips unrelated subprocesses; obfuscated lookups are cached via `DexKit` in `code_cache`.

---

## Modes & Downloads

Download matching builds from [GitHub Releases](https://github.com/yocolus/I-Am-Pad-Ultra/releases) or the [LSPosed Modules Repo](https://github.com/Xposed-Modules-Repo/io.github.ezta23x.impadultra/releases):

| Mode | Artifact | Environment | Notes |
| :--- | :--- | :--- | :--- |
| **Zygisk Mode** | `impad.ultra-zygisk-*.zip` | KernelSU / Magisk Zygisk | Standalone without Xposed; skipped apps unload cleanly with zero overhead |
| **LSPosed Mode** | `impad.ultra-*-release.apk` | Root + LSPosed / LSPatch | Convenient for existing LSPosed setups with per-app scope management |

> **Do Not Double-Inject**: Either mode works standalone for all supported apps. **Never enable both Zygisk WebUI and LSPosed for the same app simultaneously.**

---

## Supported Apps

| App | Package Name | Tested Version | Behavior |
| :--- | :--- | :--- | :--- |
| **QQ** | `com.tencent.mobileqq` | `9.3.90` | Universal cross-brand tablet co-login while preserving native device info |
| **TIM** | `com.tencent.tim` | `4.1.0` | Universal cross-brand tablet co-login |
| **WeChat** | `com.tencent.mm` | `8.0.80` | Companion tablet login while keeping phone UI and background keep-alive |
| **WeCom** | `com.tencent.wework` | `5.0.13` | Enable tablet multi-device co-login |
| **DingTalk** | `com.alibaba.android.rimet` / `com.alibaba.dingtalk.global` | `9.0.10` / `9.0.110` | Companion tablet multi-device login for both Domestic and Global editions |
| **Xiaohongshu** | `com.xingin.xhs` | `9.54.1` | Tablet multi-device login while keeping phone layout experience |
| **Pinduoduo** | `com.xunmeng.pinduoduo` | `8.34.0` | Main-process tablet login while keeping phone product feed layout |
| **Enterprise Clients** | `com.airchina.wecompro` / `com.zwfw.YueZhengYi` / `com.cscec.portal` / `cn.powerchina.pact` | — | Air China WeCom, YueZhengYi, CSCEC Portal, PowerChina Pact |

---

## Installation & Usage

### Zygisk Mode
1. Flash `impad.ultra-zygisk-*.zip` in KernelSU with ZygiskNext or ReZygisk, or in Magisk with Zygisk enabled, then reboot.
2. First installation automatically detects and enables installed compatible apps and clones; upgrades preserve your existing scope. Open the **WebUI** in KernelSU to search, toggle apps or clones, and tap **Save** to apply.
3. Without WebUI, edit `/data/adb/modules/impad_ultra_zygisk/scope.conf`, one package name per line, then save and force-stop target apps.

### LSPosed Mode
1. Install `impad.ultra-*-release.apk` and enable the module in LSPosed Manager.
2. Select target apps in the module scope, force-stop them, and relaunch.

---

## Notes & Troubleshooting

- **Avoid Dual Injection**: Uncheck an app in LSPosed before enabling it in Zygisk WebUI; enabling both modes at once causes conflicts or unexpected logouts.
- **Framework Injection Traces**: In LSPosed mode, mainstream QQ / TIM devices also run with zero method hooks, though framework-level injection traces cannot be hidden by the module itself; switch to Zygisk if risk control triggers.
- **Multi-Brand Compatibility**: Primary testing is performed on Xiaomi devices while OPPO / OnePlus / realme devices rely on OEM feature-interface hooks and cannot achieve zero residency. Please report issues on other brands or custom ROMs with logs.
- **Environment Hiding**: Pair with standard hiding setups such as Shamiko, Zygisk Assistant, or HMA if target apps detect Root, mounts, or manager packages.
- **Reporting Issues**: Please submit device model, ROM, active mode, app version, and logs via [GitHub Issues](https://github.com/yocolus/I-Am-Pad-Ultra/issues).

---

## How It Works

- **QQ / TIM**: On mainstream devices, both Zygisk and LSPosed modes apply process-local `/dev/__properties__` Copy-On-Write overrides for tablet detection properties so Native and Java reads match with zero method hooks. OPPO / OnePlus / realme / EEBBK devices automatically use OEM system-API adapters.
- **WeChat / Xiaohongshu / Pinduoduo**: WeChat hooks right after hot-patch class loading completes, scoping foldable checks to login and authentication chains while adapting `:push` for reconnection; Xiaohongshu overrides local device-type getters and cloud classification updates; Pinduoduo injects only its main process.
- **Signature Caching**: Hosts requiring obfuscation resolution scan target methods once via `DexKit` and persist descriptors in `code_cache` until host updates or hot-patches invalidate them.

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

Inspired by and referencing: [Houvven/I-Am-Pad](https://github.com/Houvven/I-Am-Pad), [SymonChu/I-Am-Pad](https://github.com/SymonChu/I-Am-Pad), [NKU100/ImPad](https://github.com/NKU100/ImPad), [roro2239/TabletHook](https://github.com/roro2239/TabletHook), and [rkdawn/SimPad](https://github.com/rkdawn/SimPad).

Built with Vibe Coding assistance for refactoring, reverse-engineering analysis, and adaptation.

Licensed under [GPL-3.0](LICENSE).
