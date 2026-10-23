# 2026-10-23 项目测试与优化审计

审计基线为中心提交 `457b0ad` 加当时已有的未提交排程修改。当前源码标记 2.0.20 / 63，但实际发布包仍为 2026-10-22 的正式 2.0.20，来源提交 `60599544`。两者分别核验，不把源码回归失败归给已发布 APK。

本轮只测试、写报告；没有修改 App 实现、测试断言、题稿、版本或发行清单。没有安装、清库、真实模型请求或真机测试。开始时 adb 连接设备为 0。

## 优先处理的问题

### P1：二轮巩固抢占剩余预算，阻断其他支的基础学习

现有 `FoundationHorizonTest.coRound2RunsWhileNetStaysOnFoundation` 实跑失败：计网基础任务期望 24，实际 12。这条测试在 2.0.20 归档中通过，当前工作区新增的二轮小节拆分和块数修改尚未提交，当前回归不能发版。

同一夹具的只读诊断：输入计组 1 节、计网 24 节；基础节点覆盖 13/25，漏排计网 12 节。2026-10-20 排完计组二轮；10-22 和 10-23 各生成一条 **755 分钟的计组二轮巩固**。剩余计网基础一直未排进截至 2027-03-31 的计划。其状态仍为未安排，没有假标完成。

关键路径在 `app/src/main/java/cn/yanxu/study/engine/FoundationHorizon.kt`：主线循环中已转复习的支调用 `placeForTrack(track, left, fullRound = true)`；若已经没有二轮整步，`roundUnitFor` 返回巩固任务，`whole=false`，最后把整个 `want` 当作巩固分钟。基础支因此拿不到当日预算。相关位置为当前文件753–755、865 行，测试失败断言在 `FoundationHorizonTest.kt:92`。

应限制巩固块长并保留其他支基础配额；补充“二轮已排完但另一支仍有基础”的覆盖和单任务上限断言。不能通过降低 24 的期望值让测试变绿。755 分钟来自合成边界夹具；默认真实目录投影另查 1092/1092 条任务，最大 95 分钟，超 120 分钟为 0，未将边界现象冒充全部默认任务异常。

### P1：定制五题卷覆盖不足

当前目录投影的基础单元覆盖清点为 **152/306 有同 unitId 的卷，154/306 无对应卷**。405 份任务卷已经在资产中，但总卷数不能证明每个新排程单元都有对应卷。

本轮新增二轮小节拆分后，在实际排入的 167 个二轮单元中，81 个有同 unitId 卷、86 个没有；巩固内容身份共 8 个，现有目录同 id 卷为 0。上述是身份清点，未冒充全部运行时材料校验或持久化绑定验收。它们均来自截至 2027-03-31 的实际投影，没有把目标之后的内容放进当前缺口。

优先按当前实际任务范围补齐每任务一份五题卷；身份和轮次不同的卷不能借用。3525 题冻结重建对账一致，不能据此声称已覆盖全部任务，也不能据此重新认定所有题目学术正确。

### P2：二轮阶段实质负荷偏低

使用现有 `ScheduleBalanceWorkloadTest` 重新生成固定 2026-10-22 起点、截至 2027-03-31 的默认目录投影；日期为可复算测试输入，不是按今天进度生成的个人学习计划。

| 阶段 | 天数 | 合法容量/分钟 | 90%目标/分钟 | 实排/分钟 | 实排÷容量 |
|---|---:|---:|---:|---:|---:|
| 基础 | 52 | 36330 | 32615 | 24074 | 66.3% |
| 二轮 | 109 | 76140 | 68355 | 18504 | 24.3% |

逐日利用率平均值分别为 66.2%、24.3%，与上表加权比率口径不同。七支基础末日为 2026-12-12，结束日相差 29 天；基础主线未排入为 0。英语范围仍未确认，整体 `complete=false`。七支守恒闸门实际读 7/7，不能替代上面的合成夹具失败。

应先修 P1，再用有材料范围的练习、真实错题回访充实二轮内容。不能靠延长同一条巩固任务、重复同题或缩小容量分母提高数字。

### P2：统一构建目录，减少重复排程计算

根 `build.gradle.kts:13` 在 Windows 中文路径下默认把 buildRoot 放到盘根 `yanxu-build`，与项目现行规则冲突；README 的对应说明仍称这种外迁正常。本轮通过 `-Pyanxu.buildRoot=F:\学习app\build\project-audit-20261023\gradle` 明确把 Gradle 输出留在仓库内。`app/build.gradle.kts` 还含仓库外 ASCII 类路径转运逻辑，应在统一构建路径时一并审查，不能把该辅助路径与源项目副本混淆。

`Repository.planFoundation` 在数据库事务内调用两次 `FoundationHorizon.project`，输入分别是清理前快照和续学占用后的快照。可优化可复用计算、按日期/单元建立查询索引；不能简单删掉其中一次而破坏预检和事务回滚。此项为源码观察，没有新的设备性能测量。当前 JVM 最慢单例 1.742 秒；真实目录新旧投影对照例 1.415 秒；这些都不是界面响应时间。

### P3：按影响清理 lint 与补设备覆盖

新跑 lint：0 error、68 warning、2 hint。14 条 ApplySharedPref、12 条依赖版本提示、28 条 UseKtx 等；不把提示数量当作 68 个已确认产品缺陷。计时状态的同步落盘涉及恢复正确性，不能机械把所有 commit 改成 apply。TaskScreen/TodayScreen 各一处 ConfigurationScreenWidthHeight 提示可随分屏与横屏验收处理。

本机没有连接设备，Android 16、真机、TalkBack、真实 AI、本次 UI 入口与持续使用速度均未新验。正式包已有 Android 13 模拟器 34 次设备证据仅按归档复核，不写成本轮重跑。

## 实际验证与覆盖

| 检查 | 本轮实际结果 | 覆盖与限制 |
|---|---|---|
| 当前源码 JVM | 93 类，707 例，706 通过、1 失败、0 error、0 skip | 选定 93/93 类；总 94 类中有意未跑 IntensiveAuditTableTest 的 3 例，防止重写其他线的受管证据 |
| 当前源码 lintDebug | 成功，0 error、68 warning、2 hint | 独立补跑；与首次因单测失败而停止的联合任务分开记录 |
| 正式包证据复核 | 94/94 XML、709 例；14/14 设备证据、34 次执行；0 error、0 warning | 读取归档，不是重新执行设备用例；APK 大小与 SHA-256 一致 |
| 冻结重建 | 3525/3525 题；150 节点、405 卷；hash/字段/难度/缺失/重复异常均为 0 | 生成器与冻结源稿核对；没有重做学术审题 |
| APK 题库回比 | 2/2 资产逐字节与工作区一致 | task_quizzes.json、horizon_task_quizzes.json |
| 发行检查工具自测 | 16/16 unittest、36/36 package 样本、身份样本 4 正+8 反及难度 4 例 | 均 exit 0 |
| 排程闸门自测 | 1 正例零误报、15/15 反例被捕获 | 实际 7/7 支台账复核通过；未覆盖到本轮 P1，不能据此放行全部排程 |
| 边界诊断探针 | 正例 1/1、故意缺节点反例 1/1；再跑 25 节边界和 306 单元真实目录 | 临时脚本、原始投影和日志在 build/project-audit-20261023/，不进交付目录 |

环境：Windows、Temurin JDK 17.0.20、Gradle wrapper 8.11.1。测试期间三份未提交排程源码/测试的内容哈希保持不变。构建和日志均在当前项目，未建立 clone、镜像、worktree 或项目副本。

## 可复现命令

```powershell
$env:JAVA_HOME='C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot'
# 最小失败复现，失败断言应为 expected 24 / actual 12。
.\gradlew.bat :app:testDebugUnitTest --tests cn.yanxu.study.engine.FoundationHorizonTest.coRound2RunsWhileNetStaysOnFoundation --console=plain '-Pyanxu.buildRoot=F:\学习app\build\project-audit-20261023\gradle'
# lint、固定目录投影与守恒闸门。
.\gradlew.bat :app:lintDebug --console=plain '-Pyanxu.buildRoot=F:\学习app\build\project-audit-20261023\gradle'
.\gradlew.bat :app:testDebugUnitTest --tests cn.yanxu.study.engine.ScheduleBalanceWorkloadTest --console=plain '-Pyanxu.buildRoot=F:\学习app\build\project-audit-20261023\gradle'
python tools/verify_schedule_balance.py --self-test
python tools/verify_schedule_balance.py --dir app/build/schedule-balance-20261022
python tools/test_review_release_evidence_20261022.py
python tools/test_package_validation.py
python tools/test_horizon_task_identity.py
python tools/review_release_evidence_20261022.py --output build/project-audit-20261023/release-evidence.json
```

93 类回归通过 rg 选取 app/src/test 中包含 @Test 的 Kotlin 文件，排除 IntensiveAuditTableTest.kt，读取各文件 package 和同名类，分别作为 --tests 参数传给 testDebugUnitTest。实际选择清单、93 份 XML、日志、探针和汇总在 build/project-audit-20261023/；普通构建产物不进入 Git。

初次 Gradle 调用把 --tests 放在 lintDebug 后而被拒；初次 python -m unittest 模块调用因 tools 未在导入路径被拒。两项均属于本次调用错误，随后已按正确入口重跑，不计为产品故障。最终 JVM 的 1 个失败和独立 lint 成功分别保留。

## 交付边界

本次为审计文档备份，未修复 P1，未生成已测试安装包，未发布。审计分支 task/project-audit-20261023 只提交本目录三份文档；原中心工作区、原暂存区与其他会话的未提交内容不纳入。提交与推送回执以该分支 Git SHA 核对，不声称其他修改已上传。
