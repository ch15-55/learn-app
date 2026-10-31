# 本轮文件所有权

根会话 01a18fd1-cc35-79f2-aa91-7dc5b746dc65；沿用 task/reliability-20261031；基线 ccb0f77ae8eed21e4ace4ec10dfa85e6beb2d215。用户经会话 01a190a0-9b6e-7023-8edf-f17f480f709e 转交并明确授权原主控执行。其他同目录会话当前 idle/只读；无相关未提交修改，暂存为空，不制造空 checkpoint。历史 Timer 登记属于已提交的日常/中心轮，本轮以用户新增明确授权细分如下，不扩至服务或 UI。

| 精确路径 | 所有者 | 当前状态 |
|---|---|---|
| app/src/main/java/cn/yanxu/study/engine/TimerSwitch.kt | A-timer 子 AI | 完成：生产不改；相关12例由主控改前/最终实跑通过 |
| app/src/test/java/cn/yanxu/study/engine/TimerSwitchTest.kt | A-timer 子 AI | 完成：补跨日重复flush组合1例；旧5例保留，最终6/6 |
| requirements/parallel-core-20261031/receipts/A-timer.md | A-timer 子 AI | 独立回执 |
| app/src/main/java/cn/yanxu/study/engine/ReminderPolicy.kt | B-reminder 子 AI | 完成：个人挡期、课程链、14日无窗口；源码已冻结 |
| app/src/test/java/cn/yanxu/study/engine/ReminderPolicyTest.kt | B-reminder 子 AI | 完成：旧4例保留，补4例，最终8/8 |
| requirements/parallel-core-20261031/receipts/B-reminder.md | B-reminder 子 AI | 独立回执 |
| app/src/main/java/cn/yanxu/study/engine/MaterialSearch.kt | C-search 子 AI | 完成：原文坐标、最近页标记、可靠单页来源优先 |
| app/src/test/java/cn/yanxu/study/engine/MaterialSearchTest.kt | C-search 子 AI | 完成：旧7例保留，补5例，最终12/12 |
| requirements/parallel-core-20261031/receipts/C-search.md | C-search 子 AI | 独立回执 |
| app/src/main/java/cn/yanxu/study/data/BackupLimits.kt | 主控 D1/D2/D3 | 核对当前安全副本容量契约 |
| app/src/main/java/cn/yanxu/study/data/BackupManager.kt | 主控 D1/D2/D3 | 核对安全副本失败生命周期及恢复事务 |
| app/src/main/java/cn/yanxu/study/data/BackupAttachments.kt | 主控 D1/D2/D3 | 核对 PDF 描述解析失败 |
| app/src/main/java/cn/yanxu/study/data/BackupRules.kt | 主控 D1/D2/D3 | 核对损坏描述预览边界 |
| app/src/test/java/cn/yanxu/study/data/BackupLimitsTest.kt | 主控 D1/D2/D3 | 容量与私有例外定向测试 |
| app/src/test/java/cn/yanxu/study/data/BackupSafetyRulesTest.kt | 主控 D1/D2/D3 | 安全副本元数据校验测试 |
| app/src/test/java/cn/yanxu/study/data/BackupAttachmentsTest.kt | 主控 D1/D2/D3 | 仅必要损坏描述回归 |
| app/src/androidTest/java/cn/yanxu/study/LargePdfBackupDeviceTest.kt | 主控 D1/D2/D3 | 本轮专有模拟器的真实恢复/取消证据 |
| requirements/parallel-core-20261031/ownership.md | 主控 | 公共文件仅主控维护 |
| requirements/parallel-core-20261031/handoff.md | 主控 | 公共交接仅主控维护 |
| requirements/parallel-core-20261031/validation.json | 主控 | 仅可复算合成结果 |
| README.md、VERSIONING.md、ARCHITECTURE.md | 主控 | 同步补修源码/候选身份，不升级正式发行 |
| build/parallel-core-20261031/ | 主控 | 临时工具/原始日志/夹具；子 AI 不写共享 build，不构建 |

每个子 AI 只处理一条线，不嵌套派生，不运行 Gradle/Git/模拟器，不触碰公共文件；源码写入必须在主控统一测试前暂停或完成。新越界发现先回报，不自行修改。主控统一审差异、运行改前/改后检查、分批提交推送。原 D1/D2/D3 目标保留。审计回执仅作静态线索，不当已复现/修复证据。

保护 intensive-20261021/audit-table.* 与所有既有/未归属未跟踪文件（包括旧 receipts），不清理、不暂存。全程原目录，无 clone/copy/worktree、reset/clean、强推、删锁。临时物只在本轮 build，API Key/真实档案/真实设备不读取。本轮未发布，旧 f8e2d60… APK 测试不能继承给补修源码。

设备归属：新建独占 yanxu-parallel-core-20261031-api33（5794/5795）和api36（5796/5797），ADB私有端口5039；仅主控串行运行。AVD框架配置/数据由SDK放在用户.android标准目录，不是项目副本，不操作其他AVD。

## 最终冻结与排除

本表主控D1/D2/D3登记的实际交付仅止于已测提交 `2e60567c5b4990ec8d3c6c80f6aff5bf38d266a3`。父会话已统一完成819/819 JVM、API33 27/27、API36 19/19；三子任务均完成并停止写源码，两台本轮模拟器及私有ADB已关闭，无在飞任务。精确证据及未验项见handoff.md、validation.json。

冻结后 `BackupLimits.kt`、`BackupAttachments.kt`、随后 `BackupManager.kt` 出现未归属修改，另有未跟踪 `BackupSafetyPolicy.kt`、`backup-protocol.md`。登记过历史路径不代表后来写入归本会话；用户明确选择“保留未归属改动，仅交付已测提交 2e60567”。以上内容原样保留、不覆盖、不清理、不暂存，当前工作树未验证；本次收口只改本表、交接、精简合成结果、三份已有回执和README/VERSIONING/ARCHITECTURE，产品源码保持已测Git快照。其他旧未归属内容继续保护。
