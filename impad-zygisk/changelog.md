> **Zygisk 模式**：下载 `impad.ultra-zygisk-1.5.5.zip`，在 KernelSU（搭配 ZygiskNext / ReZygisk）或已开启 Zygisk 的 Magisk 中刷入后重启生效，支持在 WebUI 中检查与在线更新。
> **LSPosed 模式**：下载 `impad.ultra-1.5.5-release.apk`，安装并在 LSPosed 管理器中勾选目标应用作用域后强行停止目标应用重启生效。
> **使用说明**：支持 12 款主流及政企应用与多开分身；全部支持应用均保留真机机型标识与原生手机端 UI 排版，请勿在 Zygisk 与 LSPosed 两种模式中同时对同一应用生效。

### 更新说明

- **全线统一策略（无独立机型伪装）**：移除历史独立机型伪装逻辑，全部支持应用统一保留真机 `Build.MODEL` 等硬件标识与原生手机端排版体验
- **钉钉双端完整适配**：
  - 修复国内版（`com.alibaba.android.rimet`）登录首页第三方遮罩层对「作为平板登录」与「加入会议」按钮点击事件的拦截问题，点击时自动收起遮罩并正常走完隐私确认与扫码流程
  - 开启国际版（`com.alibaba.dingtalk.global`）折叠屏扫码登录开关，并修正「More → QR Code」入口参数，使其正确以平板身份（Pad AppKey）登录
  - 引入 `DexKit` 单次批量查找并缓存至 `code_cache`，减少冷启动扫描开销
- **微信热补丁与真机折叠屏稳定性**：修复早期 Tinker 热补丁尚未就绪时挂钩并发竞态与延迟重试问题，提升宽折等真折叠屏设备误装/使用时的稳定性
- **Zygisk 在线更新与 WebUI 增强**：新增 `updateJson` 模块在线更新配置；优化 WebUI 全应用搜索、分身管理与状态诊断
- **仓库迁移与发布同步**：GitHub 主页统一迁移至 `yocolus/I-Am-Pad-Ultra`，完善 CI 自动化流程以同步双仓版本说明与 `README`

### 升级建议

- 请将模块升级至 `v1.5.5` 并重启目标应用（Zygisk 模式更新后建议重启设备一次），如遇冷启动或按钮入口未刷新，请强行停止对应应用后重新打开。
- 问题反馈请附带机型、系统版本、运行模式、应用版本与日志提交至 [GitHub Issues](https://github.com/yocolus/I-Am-Pad-Ultra/issues)。
