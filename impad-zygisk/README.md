# I'm Pad Ultra — Zygisk 模块

`io.github.ezta23x.impadultra` 的 Zygisk 原生注入实现，无需安装 LSPosed 框架即可运行全部 11 款支持应用的平板协同逻辑。

## 运行流程

1. **`preAppSpecialize`（`zygote` 上下文）**
   - 校验包名白名单、排除隔离沙盒 UID（`90000..=99999`）并读取 `/data/adb/modules/impad_ultra_zygisk/scope.conf`；未启用应用以及拼多多非主进程、微信除主进程与 `:push` 外的其余子进程直接调用 `DLCLOSE_MODULE_LIBRARY` 卸载。
   - 对 `com.tencent.mobileqq` 与 `com.tencent.tim`：优先在当前进程内对 `/dev/__properties__` 执行写时复制（COW）覆盖 `ro.build.characteristics`、`persist.sys.muiltdisplay_type`、`ro.config.zui.devicetype`、`ro.vivo.device.type` 后立即 `dlclose`；OPPO / 一加 / 真我或缺少对应属性槽位的系统自动进入 Java 层系统接口适配路径。
   - 对需进入 Java 层 Hook 的宿主：读取页对齐内存缓冲中的 `xposed_api.dex` 与 `classes*.dex`，按需通过 `memfd` 加载 `libdexkit*.so` 并初始化 ART 跳板池。
2. **`postAppSpecialize`（应用进程上下文）**
   - 通过 `InMemoryDexClassLoader` 直接从内存加载模块 DEX（不在宿主数据目录落盘 `.dex` 或 `.so`），注册 `ZygiskEntry` 与 `DexKit` JNI 方法后启动 `HookEntrance`。
3. **作用域配置与 WebUI**
   - 内置离线 `webroot/index.html`，通过 KernelSU WebUI 接口读写 `scope.conf` 与持久化备份 `/data/adb/impad_ultra_scope.conf`，保存时自动停止状态变更的目标应用。

## 构建

```bash
# 1. 编译双架构原生库（需 Rust 工具链与 Android NDK）
cd impad-zygisk/native
cargo build --release --target aarch64-linux-android
cargo build --release --target armv7-linux-androideabi

# 2. 传入已签名的 Release APK 打包模块 ZIP
cd ../..
./impad-zygisk/build-module.sh /path/to/app-release.apk
```

## 许可

[GPL-3.0](../LICENSE)
