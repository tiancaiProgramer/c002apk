# 作者与来源

## 当前维护者

**[tiancaiProgramer](https://github.com/tiancaiProgramer)**，负责本维护分支的后续开发、新增功能、问题修复与版本发布。

- 2026-10-13：发布评论配置修复、图片预览与 Live 图切换修复、二手交易商品卡片及链接支持、安装包体积与构建优化。
- 2026-10-17：统一维护者署名和来源展示顺序；后续更新说明以 tiancaiProgramer 署名，具体贡献以提交记录为准。
- 2026-10-18：内嵌官方登录流程、登录状态一次性保存、并发评论验证合并，以及未登录回复提示；对应源码和测试记录见本分支文档。
- 2026-10-18：修复平板竖屏分栏，恢复竖屏单列及横屏按窗口宽度分栏，增加方向/宽度回归验证。

## 来源与致谢

- 原项目与原作者：[bggRGjQaUbCoE/c001apk-compose](https://github.com/bggRGjQaUbCoE/c001apk-compose)。
- 本分支直接来源：[frisk1127/c001apk-compose](https://github.com/frisk1127/c001apk-compose)，基础 commit `82ffea3c746955420c1d4f00380f5a6d7a6cad02`。
- 上游历史中出现的贡献者姓名：bggRGjQaUbCoE、Frisk、Frisk1127、qpst4、ZL114514，以及 renovate[bot]。这是 Git 历史记录的名称，不推断各名称对应的个人身份。
- 此前两个本地实验提交保留原作者信息与提交历史；这些提交不是上游发布版本。
- 新版人工验证码接入的协议参考：TG-Twilight/c001apk 的公开响应及 Cookie 约定；组件由网易易盾官方提供，详见 [新装设备评论验证](docs/FRESH_INSTALL_COMMENTS.md)。

原作者、维护者与其他贡献者分别保留各自贡献的权利。原代码中的 `Created by`、Copyright 和许可声明均保留，第三方代码的具体作者见文件头及 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。本项目沿用 [AGPL-3.0](LICENSE)。

HDR 原图方向与位图池修复移植自 [frisk1127/c001apk-Revived，343-26c7966a](https://github.com/frisk1127/c001apk-Revived/releases/tag/343-26c7966a)，包含 ImageOrientationCorrector、LruBitmapPool 对应逻辑及生成图像回归用例。保留原文件版权与许可证。
