# 提示词归属

本会话沿用task/comprehensive-review-20261022，只写下一轮实施要求，不实施性能修复或题卷接入。

| 路径 | 负责线 | 范围 |
|---|---|---|
| requirements/prompt-startup-fix-20261024/ | 本会话 | 提示词、归属、交接 |
| build/comprehensive-20261022/audit.index | 本会话 | 独立Git索引，不提交 |

共享检出task/foundation-next20b-20261024保持不动；其他线源码、题稿、资产、版本、发行文件和暂存内容只读，不夹带提交。按GIT_WORKFLOW.md分批备份、推送核SHA。工具卫生检查读取当前工作区，不把它冒充本线分支旧源码的发行验证。
