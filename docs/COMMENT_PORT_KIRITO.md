# c002 评论区适配记录

本地版本为 0.1.9-rc.7。参考 [KiritoXDone/c001apk v1.10.2](https://github.com/KiritoXDone/c001apk/tree/9a8bae783d1b386e1ee8c9fc0b4bbe008654eebb) 的 [FeedViewModel](https://github.com/KiritoXDone/c001apk/blob/9a8bae783d1b386e1ee8c9fc0b4bbe008654eebb/app/src/main/java/com/example/c001apk/compose/ui/feed/FeedViewModel.kt)。保留原项目作者 bggRGjQaUbCoE、维护者 frisk1127 和 KiritoXDone 的贡献说明。沿用本仓库 [AGPL-3.0](../LICENSE)。

- 楼中楼面板单独保存楼层、作者和父评论。关闭面板或切换动态会取消旧任务，避免把上一个楼层的内容加到新楼层。编辑回复的目标独立维护。
- 列表先从原始评论取分页位置，再做本地过滤和去重。热门列表的游标单独保存。识别 noMoreDataCard，排除广告、无效 ID 和重复项。连续三页没有新增可见评论后暂停，保留继续加载入口。
- 评论直达链接缺少定位行时，尝试加载链接指定的评论及所属根评论，校验动态和评论 ID，避免重复显示置顶或已有定位行。
- 保留 c002 已有的部分评论展示和重试逻辑。完整列表失败时，热门、最近回复和楼层预览可能只覆盖部分内容。未变更认证、登录或设备信息。

回归覆盖见 CommentPagingTest、CommentReadFallbackTest 和 CommentListContractTest。真机验收分别统计去重的一级评论和指定楼层内的子回复，排除父评论、非评论卡片、占位和操作按钮。动态回复总数不充当一级评论总数。
