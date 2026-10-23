# 2026-10-22 中心收口：文件归属（中心合并线）

本会话为中心合并负责人（`task/center-closure-20261022`，基线 `e2a03ca` = `task/question-audit-2026-10-21` 尖端）。
本线**只集成已提交、可核对的内容**，并直接实施 A/B/E 三项修复与验收；其他线的已提交成果按真实提交合并，不整份覆盖对方文件。

## 唯一写入者（按提示词要求点名）

| 路径 | 唯一写入者 | 状态 |
|---|---|---|
| `app/src/main/java/cn/yanxu/study/engine/LiveSchedule.kt` | **中心**（本线接管排程线遗留） | 本轮接管并纳入 A 的修复范围 |
| `app/src/main/java/cn/yanxu/study/engine/FoundationHorizon.kt` | **中心**（本线接管排程线） | 二轮按小节排纸书练习，不再把整节压成一块 60 分钟 |
| `app/src/main/java/cn/yanxu/study/engine/TrackWorkload.kt` | **中心**（本线接管排程线） | 小节练习分钟只数动笔和订正 |
| `app/src/main/java/cn/yanxu/study/engine/TrackWorkload.kt` | **中心**（本线接管排程线） | 只在模型口径需要时改 |
| `app/src/main/java/cn/yanxu/study/engine/IntensiveSchedule.kt` / `GentlePlanner.kt` / `ExamWeek.kt` / `engine/TaskGuide.kt` | **中心**（本线接管排程线） | 随 A 联动 |
| `app/src/main/java/cn/yanxu/study/data/BackupManager.kt` | **中心**（本线接管排程线；日常线明确不改此文件） | 保留基础续导入与恢复安全边界 |
| `app/src/main/java/cn/yanxu/study/ui/StudyViewModel.kt` | **中心**（本线接管日常线遗留） | E：判分/错题闭环接线 + 保留 R3 测试缝 |
| `app/src/main/java/cn/yanxu/study/ui/TaskScreen.kt` | **中心**（日常线已提交内容保留） | E：小测提交与重做 UI |
| `app/src/main/java/cn/yanxu/study/ui/RestoreCoordinator.kt` / `ScheduleFinish.kt` / `StudyTimerService.kt` / `engine/TimerSwitch.kt` / `ui/MeScreen.kt` | **中心**（日常线已提交内容只读保留） | 除非 E 必须改动，否则不碰 |
| `app/src/main/assets/task_quizzes.json` / `horizon_task_quizzes.json` | **中心**（题目线只读） | 按冻结索引重建。405 卷含 25 份 r6，不手改答案 |
| `tools/build_horizon_quizzes.py` / `tools/rebuild_assets.py` / `tools/test_horizon_task_identity.py` / `tools/verify_frozen_rebuild.py` | **中心** | 生成器同时收 h6 与 r6；先跑正反例，再逐题对冻结哈希 |
| `requirements/evidence/1.7.13-quiz-coverage.json` | **中心** | 只随这次资产重建改写覆盖账本，不改 1.7.12 |
| `dist/**`（`manifest.json`、`*.sha256`、`validation/`） | **中心** | 只有真正打出候选包时才写。2.0.20 / 63 未占用之前不升版 |
| `app/src/main/java/cn/yanxu/study/ui/MeScreen.kt` | **中心** | 恢复失败改在备份区里说明，避免底栏条幅挡住安全副本 |
| `app/src/main/java/cn/yanxu/study/ui/TaskQuizPanel.kt` / `ui/WrongBankScreen.kt` | **中心** | 重做可作答并写入现有错题本；拍照缺答案只标待确认 |
| `app/src/main/java/cn/yanxu/study/data/TaskQuizzes.kt` / `WrongBankRepository.kt` / `engine/WrongBank.kt` / `engine/TaskQuiz.kt` | **中心** | 小测错题写入现有错题本，重做另记，不覆盖第一次成绩；未答不得分 |
| `app/src/androidTest/java/cn/yanxu/study/QuizRetryClosureTest.kt` | **中心** | 错题闭环的库内读回。设备上的整段入口另跑 |
| `app/src/androidTest/java/cn/yanxu/study/QuizRetryUiDeviceTest.kt` | **中心** | 五题入口、错题本筛选、重做前不泄答案；seed/read 用 force-stop 读回半截队列 |
| `app/src/androidTest/java/cn/yanxu/study/Upgrade220SeedTest.kt` | **中心** | 在 2.0.19 正式包上播种档案、作答、书签、图片和 PDF。升级前才清库 |
| `app/src/androidTest/java/cn/yanxu/study/Upgrade220VerifyTest.kt` | **中心** | 覆盖升级到 2.0.20 后读回，不卸载、不清库 |
| `app/src/test/java/cn/yanxu/study/data/QuizEntryTest.kt` | **中心** | 已提交且无草稿时首页入口是查看结果；进行中草稿仍可作答 |
| `app/src/test/java/cn/yanxu/study/engine/TaskScopeQuizTest.kt` | **中心** | 405 卷身份允许 h6 与 r6，不把 r6 改写成 h6 |
| `app/src/test/java/cn/yanxu/study/engine/FoundationHorizonTest.kt` | **中心** | 二轮按小节纸书练习排两块，第一块身份仍是节点#r2 |
| `app/src/test/java/cn/yanxu/study/engine/Acceptance172RegressionTest.kt` | **中心** | 导数题按已核验题干核对，不再要求旧词「求导」 |
| `app/src/test/java/cn/yanxu/study/engine/Deep1711RulesTest.kt` | **中心** | 指名订正按重建后的解析核对，旧错句仍须不出现 |
| `app/src/androidTest/**/RestoreFailureUiDeviceTest.kt` | **中心** | 重选仍用真实触摸和原来的副本 ID；本轮只在产品挡住按钮时改定位 |
| `tools/verify_schedule_balance.py` | **中心** | A4：补逐单元守恒闸门与自测 |
| `app/src/androidTest/**/DailyUse*DeviceTest.kt` | **中心**（接管日常线未提交内容） | 旋转夹具补 `personal-timetable:v1`，避免启动导入课表后整库重排 |
| `app/src/androidTest/java/cn/yanxu/study/NavigationTest.kt` | **中心** | 「建立我的学习计划」后放开主线程再等今日页。直接跑全程排程约 56 秒，上限 120 秒 |
| `app/src/androidTest/java/cn/yanxu/study/TaskQuizDeviceTest.kt` | **中心** | 选项在懒列表里先滚到再点真实文案，不用语义动作绕过 |
| `tools/package_validation.py` | **中心** | 真实模型范围不再写死「只改排程口径与 PDF」 |
| `tools/test_package_validation.py` | **中心** | 正例要求声明没调用模型，反例拒绝旧功能清单 |
| `tools/comprehensive_review_20261022.py`、`review_release_evidence_20261022.py`、`test_review_release_evidence_20261022.py`、`verify_205_release.py`、`verify_h6_cpp_outputs.py` | **其他线（测评/fix-closure），中心只做保全提交** | 原样保全，不修改、不据此下结论 |
| `requirements/evidence/intensive-20261021/audit-table.{json,md}` | **其他线**，中心只做保全提交 | 原样保全 |
| 仓库根 `handoff.md` | **其他线**，中心只做保全提交 | 原样保全 |
| 仓库根 `.parpdf-*.txt`（14 个未跟踪临时探针） | **PDF 并行线** | **不属于中心**，不删不改、不提交；提示词违反「临时产物只放 build/」，交原负责人清理 |
| `drafts/**`、`requirements/medium-plus-2026-10-21/**` | 题目线 | 只读 |

## 纪律

- 本线只改上表中「中心」行；其他行的改动一律不 reset、不 clean、不覆盖。
- 合并 `task/schedule-balance-20261022`、`task/daily-use-20261022`、`task/fix-closure-20261022`、
  `task/comprehensive-review-20261022` 时按**实际合并 diff** 核对共享文件，不整份选一方覆盖另一方。
- 临时产物只放 `build/center-closure-20261022/`。
- 不升版本：本轮最大已用仍为 2.0.19 / versionCode 62，`2.0.20 / 63` 只有中心在真正出包时才确认占用。