# ce-fix-20261103 归属与执行入口

根会话：01a1a1ce-6fd1-7290-a241-62d579f2e807；2026-11-03，Asia/Shanghai。
授权：当前候选补测→确认缺陷→最小修复→回归→最终报告，不发布。

接手共享检出`task/audit-fix-20261102`，HEAD `fc62a8510400fcc8c7b7b50c3f1a3879160c4286`，origin为指定learn-app仓库，暂存空。报告分支`690dd6c6…`只是报告备份，不是App基线。原验收聊天本轮快照idle，无java/gradle构建进程；旧模拟器/adb/python仍归原线，不占用。

本线使用`task/ce-fix-20261103`；确认原线idle且无构建后在当前目录创建分支，保留所有已有改动。相关自有旧成果不存在，无修改前checkpoint可做，不制造空提交。

| 路径/资源 | 负责线 | 状态 |
|---|---|---|
| requirements/ce-fix-20261103/** | 主代理 | 归属、事前用例登记、最终交付和Git |
| build/ce-fix-20261103/root/** | 主代理 | 原始身份、构建、设备、UI和复算临时产物，不入Git |
| build/ce-fix-20261103/backup/** | 子代理A | 备份分析/回执和测试工具设计 |
| app/src/androidTest/java/cn/yanxu/study/CeFix20261103BackupDeviceTest.kt | 子代理A | 本轮新建测试，逐阶段/逐对象/附件摘要，禁止操作设备 |
| build/ce-fix-20261103/schedule/** | 子代理B | 排程分析/回执 |
| app/src/androidTest/java/cn/yanxu/study/CeFix20261103ScheduleDeviceTest.kt | 子代理B | 本轮新建排程补测，禁止构建设备 |
| build/ce-fix-20261103/quiz/** | 子代理C | 配卷与旅程分析/回执 |
| app/src/androidTest/java/cn/yanxu/study/CeFix20261103QuizDeviceTest.kt | 子代理C | 本轮新建生产配卷补测，不操作设备 |
| app/src/androidTest/java/cn/yanxu/study/CeFix20261103JourneyDeviceTest.kt | 主代理 | 本轮真实MainActivity界面流程与保存读回 |
| app/src/androidTest/java/cn/yanxu/study/CeFix20261103VocabularyContinuationDeviceTest.kt | 子代理B（父协调新增） | 当前日后续词义任务有合法已学词表的生产配卷反例；只写新测试，不改生产 |
| app/src/main/java/cn/yanxu/study/data/TaskQuizzes.kt | 主代理 | C0d已证VC01当前日合法词仍0题、VC02无关词表使概念卷stale；现授权两处最小规则修复及安全旧身份兼容 |
| app/src/main/java/cn/yanxu/study/ui/MaterialSearchDialog.kt | 主代理 | C2d API33真实UI两次复现导入按钮0宽；CE-F03只给标题weight保留操作宽度，既有OCR/数据契约不改 |
| app/src/main/java/cn/yanxu/study/data/PrintPdf.kt | 主代理 | C3b实际长题PDF答案跨4/5页，首页误指最后一页；CE-F04只修页范围提示，等在飞采集结束再改 |
| app/src/test/java/cn/yanxu/study/engine/CeFix20261103VocabularyRuleTest.kt | 主代理 | 本轮新增纯规则回归；不修改旧测试断言 |
| app/src/test/java/cn/yanxu/study/engine/IntensiveAuditTableTest.kt | 主代理 | 仅增加可选证据输出根路径，防全量JVM覆盖他人未提交audit-table；全部旧断言不变 |
| 专用AVD yanxu-ce-fix-20261103-api33/api36 | 主代理 | 新建/本轮独占；不使用原线5795/5797设备 |

保护：原线BackupManager.kt、LiveSchedule.kt、ScheduleAwareReminderWorker.kt、AuditFix20261102Round3Test.kt四份差异及四份Acceptance测试仅只读纳入输入哈希，不代提交、不复制实现、不改动；原acceptance/comprehensive报告目录、全部未归属requirements变更和原失败证据原样保留。BackupManager/LiveSchedule及原Round3测试有其ownership明确登记；ScheduleAwareReminderWorker既有去重差异未在原归属表补行，保持未接管，仅记录外部输入实际字节。本轮只在无并发写入时验证工作树候选，不取得其他线修改/提交归属。无法取得完整可冻结输入或发现漂移则隔离受影响测试，不能伪称纯HEAD包。

构建/播种/设备测试/性能串行，仅主代理执行；分析并行，子代理不建分支、不派生、不提交。正常app/build构建，--rerun-tasks，不外迁buildRoot、不创建项目副本/worktree。临时工具和原始数据仅本轮build，旧证据不覆盖。每个新工具正例、故意反例、缺项自测，结果由外部脚本从磁盘复算。

原始候选采用C0编号冻结输入与包身份；如本线修复生产输入则另立C1，所有结果分开。同批续修保持2.0.33/76，未改dist/包名/证书，不发布；仅有新普通版本确需升版时按VERSIONING当前规则一次递增，主代理负责判断。

Git仅暂存本线明确文件，不包含原线差异；分批检查、提交、推本线核SHA。报告与交接区分快照、包含外部未提交输入的被测工作树候选与正式发布。用户喊停先停本轮所有子代理/后台任务再checkpoint，半成品标未交付。
