> **Zygisk 模式**：下载 `impad.ultra-zygisk-1.5.8.zip`，刷入后重启即可，支持在线检查更新与 WebUI 管理作用域。
> **LSPosed 模式**：下载 `impad.ultra-1.5.8-release.apk`，勾选目标应用后强行停止目标应用重开。
> **注意**：请勿在 Zygisk 与 LSPosed 中同时对同一应用生效。

### 更新说明

- **钉钉国际版平板扫码修复**：修复钉钉国际版（`com.alibaba.dingtalk.global`）点击平板登录时误走国内站域名、导致扫码后立即提示二维码过期的问题。
- **微信早期挂钩优化**：新增 Tinker 早期缓存生效入口并校验热补丁 ClassLoader 一致性，进一步收紧冷启动初始化窗口。
- **KernelSU 商店适配**：补充 KernelSU Modules 商店配置，优化双渠道自动发版流程。

### 升级建议

- Zygisk 用户覆盖刷入并重启即可，原有配置自动保留；
- LSPosed 用户覆盖安装后强行停止目标应用重开。
