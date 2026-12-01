# I'm Pad Ultra — Zygisk 模块

I'm Pad Ultra（`io.github.ezta23x.impadultra`）的 Zygisk 免框架模块，通过 KernelSU / Magisk Zygisk 注入实现全部 11 个支持应用的平板协同模式，提供比 LSPosed 更隐蔽、更稳定的运行体验（**尤其是 QQ 零 Hook 防风控**）。

## 架构与原理

1. **`preAppSpecialize` 前置处理与全品牌 QQ 兼容**：
   - 校验包名白名单、隔离沙盒 UID 与 `/data/adb/modules/impad_ultra_zygisk/scope.conf`。未勾选应用直接 `DLCLOSE_MODULE_LIBRARY` 卸载。
   - 对 `com.tencent.mobileqq*` 优先使用零 Hook 进程内属性页 COW（`ro.build.characteristics`、`persist.sys.muiltdisplay_type`、`ro.config.zui.devicetype`、`ro.vivo.device.type`）后立即 `dlclose`；对 OPPO / 一加 / 真我或属性槽位受限 ROM 自动回退至极简系统接口适配器。
   - 对非零 Hook 宿主直接在 `preAppSpecialize` 完成 `xposed_api.dex` / `classes*.dex` 内存加载、`libdexkit*.so` `memfd` 加载及 ART 跳板池初始化，彻底兼容 Google Play 版微信（`targetSdkVersion = 35`）在未勾选 LSPosed 环境下的独立运行。
2. **`postAppSpecialize` 激活与隐藏**：
   - 将常驻对齐 DEX 缓冲注入 `InMemoryDexClassLoader`，绑定 `ZygiskEntry` / `DexKit` JNI 符号后启动对应宿主适配器。
3. **KernelSU WebUI**：
   - 内置纯离线 `webroot/index.html`，通过 `window.ksu.exec` 读写 `scope.conf` 与持久化备份 `/data/adb/impad_ultra_scope.conf`，支持一键强行停止生效。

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
