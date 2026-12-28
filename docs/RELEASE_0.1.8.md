**维护与修复 · [tiancaiProgramer](https://github.com/tiancaiProgramer)**

### 设备参数

- 修复联想拯救者 Y700 五代、Y700 无极等机型打开参数时报 `Expected BEGIN_ARRAY but was BEGIN_OBJECT` 的问题。详情和配置对比现在能读取两种参数格式。
- 修正部分屏幕尺寸和分组标题中显示的转义字符，例如 `8.8&amp;quot;` 现在显示为 `8.8"`。
- 机型首页已返回版本信息时，即使参数标签的列表加载失败或为空，仍可点开版本详情和对比。实际内容仍需详情接口可用。
- 请求失败时显示 HTTP 状态码。遇到 HTTP 567 时会提示站点暂时限制了访问，可稍后重试。

### 升级与验证

下载 **c002apk-0.1.8.apk** 即可覆盖升级。沿用原签名和包名 `com.example.c001apk.replyfix`，versionCode 284，可从 0.1.7 或 0.1.8-rc.2 保留数据升级。

正式版与 rc.2 的应用源码一致。MIX Fold 3（Android 17）上使用 rc.2 验证了两款 Y700 的 24GB+1TB 详情、上下滚动及各自的三版本对比。Android 15 模拟器另验证了小米 15 的 16GB+1TB 详情。70 项单元测试通过。构建和验证范围见附件 VALIDATION.json。

[源码与致谢](https://github.com/tiancaiProgramer/c002apk/blob/v0.1.8/AUTHORS.md) · [构建说明](https://github.com/tiancaiProgramer/c002apk/blob/v0.1.8/docs/BUILDING.md) · [许可](https://github.com/tiancaiProgramer/c002apk/blob/v0.1.8/LICENSE) · [反馈问题](https://github.com/tiancaiProgramer/c002apk/issues)
