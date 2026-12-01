# I'm Pad Ultra — Zygisk 模块

I'm Pad Ultra（`io.github.ezta23x.impadultra`）的 Zygisk 免框架模块，通过 KernelSU / Magisk Zygisk 注入实现全部 11 个支持应用的平板协同模式，提供比 LSPosed 更隐蔽、更稳定的运行体验（**尤其是 QQ 零 Hook 防风控**）。

## 架构与原理

1. **`preAppSpecialize` 前置过滤与 QQ 零 Hook COW**：
   - 校验包名白名单、隔离沙盒 UID 与 `/data/adb/modules/impad_ultra_zygisk/scope.conf`。未勾选应用直接调用 `DLCLOSE_MODULE_LIBRARY` 卸载，零文件写入、零内存驻留。
   - 对 `com.tencent.mobileqq*` 使用写时复制（COW）将 `/dev/__properties__/*` 按 `MAP_PRIVATE | MAP_FIXED` 重映射为进程私有页并设置 `ro.build.characteristics = tablet`（含折叠屏标志修正），随后立即 `dlclose` 卸载自身，不在 QQ 进程留存任何 `.so`、DEX 或 ART Hook。
2. **`postAppSpecialize` 无痕内存加载（兼容 Android 15 `targetSdkVersion = 35`）**：
   - 安装阶段已在模块目录展开 `classes*.dex` 与对应 ABI 的 `libdexkit*.so`（`system_file` 上下文），不再向宿主 `code_cache` 释放任何可执行文件，彻底避开 Google Play 微信等高版本应用的 SELinux `W^X` 限制。
   - 需要 DexKit 的宿主通过 `android_dlopen_ext(ANDROID_DLEXT_USE_LIBRARY_FD)`（必要时回退 `memfd`）加载并主动 `RegisterNatives` 绑定全部 JNI 方法，随后擦除 `/proc/self/maps` 路径痕迹并常驻对齐 DEX 缓冲。
   - 通过 `LoadedApk` / `Instrumentation` 多引导节点加载 `ZygiskEntry`，复用统一 Kotlin Hook 规则（含微信登录/保活作用域精准隔离与调用方 ART 去优化）。
3. **KernelSU WebUI**：
   - 内置纯离线 `webroot/index.html`，通过 `window.ksu.exec` 读写 `scope.conf` 与持久化备份 `/data/adb/impad_ultra_scope.conf`，支持一键切换与强行停止变更应用。

## 构建

```bash
# 1. 编译 native（双 ABI），需 rustup + Android NDK
cd impad-zygisk/native
cargo build --release --target aarch64-linux-android
cargo build --release --target armv7-linux-androideabi

# 2. 打包模块 ZIP（payload 使用 assembleRelease 签名 APK）
cd ../..
./impad-zygisk/build-module.sh /path/to/app-release.apk
# 产出 impad-zygisk/release/ImPad-Ultra-v<ver>-zygisk.zip
```

## 安装与升级

- 刷入 `impad.ultra-zygisk-*.zip` 后重启即可生效（默认仅启用 QQ）。
- 覆盖升级时会自动保留原有 `scope.conf` 配置并清理旧版 `1.4.x` 遗留的 `code_cache/.oat_rt_*` 文件。
- 请勿在 LSPosed 中同时勾选已在 Zygisk WebUI 启用的宿主应用。

## License

[GPL-3.0](../LICENSE)
