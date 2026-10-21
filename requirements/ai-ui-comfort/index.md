# 助手结果卡真实点击与操作舒适度 — 证据索引

| 交付物 | 路径 |
| --- | --- |
| 验收报告 | `requirements/ai-ui-comfort/acceptance.md` |
| 设备测试（3 组旅程） | `app/src/androidTest/java/cn/yanxu/study/AiUiComfortDeviceTest.kt` |
| 截图证据 | `requirements/ai-ui-comfort/evidence/` |

## 证据一览

| 文件 | 对应旅程与状态 |
| --- | --- |
| `uic-u01-01-preview.png` | U01 预览卡：待确认、未写入、含前后差异 |
| `uic-u01-02-confirmed.png` | U01 确认执行后：已完成 |
| `uic-u01-03-undone.png` | U01 撤回后：已撤回、读回原值 |
| `uic-u01-04-cancelled.png` | U01 取消后：已取消、数据未变 |
| `uic-u02-01-concept-card.png` | U02「查看概念卡」打开的是本次修改的那张同名卡 |
| `uic-u02-02-returned.png` | U02 返回后：同一会话、卡回到视口内、草稿与附件都在 |
| `uic-u02-02-task.png` | U02「打开任务」走任务详情，不与概念卡串路由 |
| `uic-u03-normal-portrait-{ime,draft}.png` | U03 正常字号竖屏：键盘弹出后输入区仍可用；草稿不丢 |
| `uic-u03-scale13-portrait-{ime,draft}.png` | U03 1.3 倍竖屏 |
| `uic-u03-scale2-portrait-{ime,draft}.png` | U03 2 倍竖屏 |
| `uic-u03-landscape-400dp-{ime,draft}.png` | U03 约 400dp 横屏 |

（`-ime` 图是键盘弹出后的状态，`-draft` 图是该组布局写入草稿并重新进入后的状态。）

## 本轮真实修复

| 编号 | 位置 | 问题 | 修复 |
| --- | --- | --- | --- |
| P1 | `ui/AiChatScreen.kt` | 从结果卡跳去目标页再返回，列表被甩到会话末尾，刚才那张卡找不回来 | 跳转前记视口锚点，返回时 `scrollToItem` 恢复 |
| P2 | `ui/AiChatScreen.kt` | 「发送」「添加图片」可点区域只有 40dp，低于 48dp 无障碍推荐值 | 两个 `IconButton` 加 `sizeIn(minWidth/minHeight = 48.dp)` |

本轮**实际模型生成请求 = 0**；不调用 API、不需要 Key。
本轮**不升版、不重建发行包、不改 `dist/`**（版本位 2.0.17/code60 由并行的排程改造线预留，
且构建期内共享目录有该线未提交改动），理由见 `acceptance.md` 的「关于被测包与版本」。
