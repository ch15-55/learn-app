# 提示词交接

新增prompt.md，供中心先修版本台账整表判重、重复排程和真实写入饥饿，再接二轮首批20卷。已核读源码：putRecord确实每次dao.versions()全表判重；StudySnapshot.record是内存查找，不可直接改为DAO异步读取；“今天已排过”标记不可屏蔽19:00顺延。

性能数字仅引用startup-review-20261024对正式2.0.24的独立报告，本线未重复测量或实施修复。二轮题稿6a609bd只到源稿，接入493→513是其旧基点预计数，最终需集合复算。本次工作区VERSIONING已到2.0.25/code68，卫生检查读取6/6、missing0、errors0；不沿用此前发行中间态的卫生失败。

本会话只写本目录三份文档，不改App、题稿、资产、版本、dist或他人暂存。task/comprehensive-review-20261022独立索引备份，共享检出不切换，未建副本/工作树。按GIT_WORKFLOW.md检查并推送，提交及远端SHA以本线Git核验结果为准。
