# 日常操作手感核查

沿用本聊天task/device-compatibility-20261023，起点8424e577bd6d60e71497b0dda56be80bd6be40a0。共享检出不切分支；直接在F:\学习app，使用build内独立索引提交，不建副本/worktree，不派Agent。

| 路径 | 负责线 | 范围 |
|---|---|---|
| app/src/main/java/cn/yanxu/study/ui/TodayScreen.kt | 本线 | 未完成筛选包含焦点任务，修正假空态；切换后滚至清单开头露出结果 |
| app/src/main/java/cn/yanxu/study/ui/TaskScreen.kt | 本线 | 填结果落点、教学正文长按选择；不改计时/提交/判分逻辑 |
| app/src/main/java/cn/yanxu/study/ui/Components.kt中TaskCard状态文案 | 本线 | 清除阶段/状态重复显示；上轮subjectNames改动已备份，不覆盖或重复提交他线内容 |
| app/src/androidTest/java/cn/yanxu/study/UsabilityFlowDeviceTest.kt | 本线 | 合成设备真实点击/长按回归 |
| requirements/usability-20261024/ | 本线 | 核查结果、交接与待验项 |
| build/usability-20261024/ | 本线 | 构建槽、日志、截图与临时证据，不提交 |

开工TodayScreen/TaskScreen无现有diff，旧登记为已收口中心/日常线；本轮用户要求继续找交互问题，接手上述局部。其他线正在收口2.0.24，StudyTimerService/StudyViewModel/题稿/资产/发行文件均不改、不代提；不使用emulator-5782。Components既有subjectNames及Navigation等本线补丁已备份，当前只新增上表范围。无新相关已有修改需checkpoint。正式版身份以VERSIONING为准，源码补丁待统一集成，不自行发版。

2026-10-24截图复核补记：TodayScreen额外移除“少排N分钟”前台缺口提示，遵守AGENTS不展示排不下缺口的要求；不改变排程或内部统计。Components仅新增TaskCard文案去重；subjectNames仍保留上轮已备份原值。
