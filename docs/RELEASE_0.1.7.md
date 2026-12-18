**维护与新增功能：[tiancaiProgramer](https://github.com/tiancaiProgramer)**

### 设备参数

- 参数详情和配置对比加载失败时，可直接点“重试”，保留之前选择的版本和对比方式。
- 切换配置或关闭面板时取消旧请求，避免迟到的结果覆盖当前内容或重新打开面板。
- 修正存储容量单位重复显示的问题，例如 `1TBGB` 现在显示为 `1TB`。

### HDR 图片

旋转图片时同步处理 HDR 增益图，保留亮度映射参数，避免 HDR 位图被当作普通解码缓冲区复用。感谢 [frisk1127 的上游修复](https://github.com/frisk1127/c001apk-Revived/releases/tag/343-26c7966a)。

### 升级与验证

下载 **c002apk-0.1.7.apk** 即可覆盖升级。版本号 0.1.7，versionCode 281，沿用包名 `com.example.c001apk.replyfix` 和原发布签名，启用 R8 与资源精简。可从 0.1.6 和 0.1.7-rc.2 保留数据升级。

本版应用代码与 rc.2 一致。小米 15（Android 16）已用 rc.2 实测四种容量详情、断网恢复、跨机型对比，以及酷安 HDR 图片自动加载、手动查看原图、切图和退出。另用独立测试包检查请求取消、HDR 增益图与图文草稿。未测 Android 14 真机或屏幕物理亮度。构建与测试范围见附件 VALIDATION.json。

[源码与致谢](https://github.com/tiancaiProgramer/c002apk/blob/v0.1.7/AUTHORS.md) · [构建说明](https://github.com/tiancaiProgramer/c002apk/blob/v0.1.7/docs/BUILDING.md) · [许可](https://github.com/tiancaiProgramer/c002apk/blob/v0.1.7/LICENSE) · [反馈问题](https://github.com/tiancaiProgramer/c002apk/issues)
