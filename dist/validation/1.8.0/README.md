# 1.8.0 本地验收摘要

日期：2026-10-19。构建：release 1.8.0 / code 27。设备：隔离 AVD `yanxu-audit172`（Android 13 / API 33，emulator-5554）。原始截图与 UI dump 留在本机 `_review/`，不提交。

## 已实际执行

- `:app:testDebugUnitTest`：302 项通过，0 失败，0 跳过（31 个测试类，XML 在本目录）。
- `:app:assembleRelease`：成功，`lintVitalRelease` 通过。
- 安装 `dist/YanXu.apk` 到 `yanxu-audit172` 并启动。
- F01：复盘→错题本→收一道错题（纯文字、无图）→连续答对 1 次→标为已会→已会列表→移回未会→随机复习 1 题（答案先隐藏）→答对→本轮结束。
- F08：推送 `math.ics` 到 Downloads→导入页选文件→解析为“Data Structures 周1 10:00–11:40 第1–16周”→预览→确认应用→课程出现→撤回→原 36 条课表恢复。
- F09：今日→开始专注→返回首页（“暂停计时”与底部计时条）→重进同一任务仍“计时中”→暂停。状态卡显示“管控未生效：无障碍服务未开启”。
- F02/C12：学习报告页渲染“有效耗时校准”和“本周一个调整建议”，样本不足时如实提示。

## 未通过/未执行

- connected `NavigationTest` 1/1 失败：`NavigationTest.kt:49` 期待 `kind=="理解"`，清库后当前 `FoundationHorizon` 生成 `kind=="基础"`。断言未删除、未跳过；未算本版通过。
- 未执行真实 DeepSeek 付费调用；未执行全量 instrumented、升级、重启、ZIP 往返、TalkBack、大字号、横屏、真机或 Android 16。
- 签名与包信息见 `signature.txt`、`apk-badging.txt`、`apk-sha256.txt`。
