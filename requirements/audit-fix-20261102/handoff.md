# 交接：审计修复轮 2026-11-02（第二轮续修与补验）

根会话 `mvs_955acd80e37b492e9cde0ae1be2eebaa`；目录 `F:\学习app`；分支 `task/audit-fix-20261102`；origin `https://github.com/ch15-55/learn-app.git`。
第一轮基线 `1a70851cbca9b3bcf0de6d8150116257fc7bbbb5`（审计轮基线），第一轮收口 `953ff1a08b8045f5b42d84cb0743077611f57f7e`。
逐项状态见 [issues.md](issues.md)；路径归属见 [ownership.md](ownership.md)。

本轮是第一轮的**同日续修与补验**：修完审计里剩下 9 项未修（A11、A12、A14、A17、A22、A28、A31、A40、A42），
纠正 A18 的口径偏差，并复核 A05/A06/A08/A30/A36/A39 六项"已标完成"的残留边界。

## 一、可复算结果

| 检查 | 命令 | 已读/期望/遗漏 | 通过/失败/跳过 |
|---|---|---|---|
| 全量 JVM | `.\gradlew.bat :app:testDebugUnitTest` + `python -X utf8 build/parallel-core-20261031/recount_tests.py app/build/test-results/testDebugUnitTest` | 111 类 / 897 例 / 遗漏 0 | 897 / 0 / 0 |
| 本轮新增规则回归 | `--tests cn.yanxu.study.engine.AuditFix20261102Round2Test` | 1 类 / 26 例 | 26 / 0 / 0 |
| lint | `.\gradlew.bat :app:lintDebug` + `python -X utf8 build/audit-fix-20261102/count_lint.py` | 59 条诊断 | 0 错误 / 57 警告 / 2 提示 |
| 题库内容审计 | `python -X utf8 tools/audit_h6_quizzes.py` | 514 份 / 2570 题 | 重复题干 0、长度泄答 0，退出码 0 |
| 阶段二台账复校 | `python -X utf8 tools/check_phase2_ledger.py phase2-rewrite-16` | 源稿 11 份 / 台账 11 份 / 题目 70 道 | 通过，afterHash 与磁盘现文相符 |
| 仓库卫生 | `python -X utf8 tools/check_repository_hygiene.py` | 6 / 6 入口，42 个根条目 | errors 0、missing 0 |
| 备份内容检查 | `python -X utf8 tools/git_backup_check.py` | 分批暂存实际字节 | problems 0 |

分母变化：上一轮 110 类 / 871 例 → 本轮 **111 类 / 897 例**（新增 1 个测试类、26 例；既有 871 例全部仍通过）。

### 设备层（专用模拟器，私有 ADB 端口 5039）

| 设备 | AVD 名 | 用例 | 结果 |
|---|---|---|---|
| `127.0.0.1:5795`（API33） | `yanxu-parallel-core-20261031-api33` | `AuditFix20261102Round2DeviceTest` 9、`PaperExamDeviceTest` 4、`PrintPdfDeviceTest` 1、覆盖升级 seed/readback 2 | **16 / 16 通过，失败 0** |
| `127.0.0.1:5797`（API36） | `yanxu-parallel-core-20261031-api36` | 同上 | **16 / 16 通过，失败 0** |

运行器：`python -X utf8 build/audit-fix-20261102/run_device_tests.py <serial> <avdName> <ClassName> ...`
（脚本先核对 `ro.boot.qemu.avd_name` 与声明一致，只允许 `yanxu-*`，不碰真实手机）。
原始输出留档：`build/audit-fix-20261102/device-*.txt`。

设备用例覆盖：WorkManager 队列重建与去重、换科撤回落库、聊天删除/恢复的内存与磁盘、
假模型下的执行层授权、PDF 删除故障注入与重试、取消删除时的原件保护、
真实 PDF 渲染的裁切检查（`PdfRenderer` 逐页渲染）、小测按会话去重、整卷绕过与幂等。

## 二、候选包身份（已测，未发布）

| 项 | 值 |
|---|---|
| 候选来源 | 工作树 = 提交 `91f1f55`（代码）+ `8fec4ff`（题稿资产）；`git diff HEAD -- app/src/main` 为空 |
| release APK | `app/build/outputs/apk/release/app-release.apk`，20,843,518 字节，SHA-256 `454243b2e22f6c877d811e7f99905d3c5dbd583adb2108f63415286adcc574d9` |
| release 测试 APK | `app/build/outputs/apk/androidTest/release/app-release-androidTest.apk`，2,000,060 字节，SHA-256 `cfe07c4b07812aef7106d0ab09d3fe38e362d6d07c3fd27c18e5de47c87e88ca` |
| 包名与版本 | `cn.yanxu.study`，versionName `2.0.33`，versionCode `76`，minSdk 26 / targetSdk 36，**非 debuggable** |
| 签名 | apksigner 实测 v2、v3 有效；证书 SHA-256 `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`（与正式包 2.0.31 同一张证书，未换密钥） |
| 装机摘要 | 两台模拟器 `pm path` 拉出的 base.apk 摘要均等于候选包 SHA-256 |
| 覆盖升级 | 先 `install -r -d dist/YanXu.apk`（2.0.31/74，SHA-256 `bf11e8fc8298565489c3787f62b3b15bb81ca807ce73258c2650820d3f89c8b3`），再 `install -r` 候选包（2.0.33/76）；**不卸载、不清库**，firstInstallTime 不变（API33 `2026-10-31 07:04:35`、API36 `2026-10-31 07:06:36`） |
| 数据身份读回 | 覆盖升级前写入的任务、笔记草稿、作答、错题与订正、计时记录，升级后逐项读回一致（`AuditFix20261102UpgradeReadbackDeviceTest` 通过） |

**这不是正式发布**：`dist/` 未改，正式包仍是 2.0.31/74；未创建 Release 或 Tag；未推 main。

## 三、本轮改了什么（按批次）

1. **整卷（A11/A12）**：仓库层拦住普通完成；结束流程统一为任务+会话+考试记录同一事务提交、重复提交幂等、活动指针正确释放；每组满分可改、独立程度与限时状态由用户如实选择；实际用时只认真实计时，没有就记 0 分钟并写明，不顶替计划时长；旧整卷记录按"未记录"兼容，不被猜成 true/false。
2. **提醒调度（A17）**：去重键改成"时刻相同**且**那一轮排队仍有效"（新增排队轮次令牌）；改提醒小时、开关、AI 通道、恢复备份、启动五条路径都重建课表提醒队列。
3. **排程（A18）**：考试周减量从"当天总量层"改到"份额层"，只减新学；复习/巩固/错题份额不打折；实时顺延里复习类任务用不减量的预算；假期上限仍是当天硬上限；`examAdjustedMinutes` 改四舍五入（0.35 的二进制误差曾少算一分钟）。
4. **换科撤回（A22）**：交换时落"交换后快照"；撤回前逐项比对当前状态并重查课程、个人挡期、可学习窗口与当天其它任务；后来手动改过的安排一律保留；旧记录缺快照时保守拒绝。
5. **聊天（A28）**：引入聊天代次与删除墓碑；恢复、删除、刷新、草稿保存、在飞回复五条路径都有代次或墓碑保护；并发新建的合法会话不会被整体覆盖抹掉。
6. **AI 授权（A31）**：领域词表与工具归属抽到 `AiDomains`；新增领域关卡，用户点名了领域就只能改这些领域；"只改生词释义"时合法格式的 `reminders.update` 被拒并说明理由；明确授权的多领域操作放行。
7. **AI 撤回（A30）**：提醒分支的"当前值"改读**真实设置桥接**（不再读只由 AI 写的镜像）；`timetable.add` 撤回加判据；缺 after 的旧记录改为保守拒绝。
8. **错题订正（A08）**：用户订正独立存 `meta.userAnswer`，不再覆盖 `yanxu-wrong-v1:` 题面快照；"清空订正"真的清得掉；打印、详情、重做、追问都改用统一取法。
9. **讲题反馈（A36）**：`ExplanationRecord` 记题干指纹与修订号；落库前比对版本并校验对象存在，迟到反馈被拒、删掉的题不留孤儿记录；改题干时 AI 答案一并作废。
10. **完成副本统计（A06）**：升级前的裸 UUID 完成副本按"采用客观成绩"标记兼容识别，报告与掌握统计不再把它当复测。
11. **小测去重（A05）**：改为按**一次作答会话的身份**判定；同会话连点幂等，同日重做与跨日重做都独立保存；草稿/辅助标记/会话的残留一并清掉。
12. **资料迁移（A39）**：旧聚合行在**启动期**、任何受限整行读取之前拆分（分片读、先写分行后删旧行、幂等）；新旧行同 id 时分行优先。
13. **PDF 删除（A40）**：事务只改记录与写待删清单，**提交之后**才删文件；删不掉留在清单里下次重试；仍被引用的原件不会因取消、日志写失败或事务回滚而丢失。
14. **打印分页（A42）**：按 `StaticLayout` 真实行高切分文本行并跨页续绘，页码移到页眉、页脚下沿留白可核对；长题干、长解析、选项、答案区都按同一口径走。
15. **题稿（A14）**：纠正 cs-081 s0 q2 的解析矛盾；两对重复题按"实质改写"重写（不是换题号、换标签或删题），同步题稿、清单、审核记录、运行时资产与阶段二台账。

## 四、未验边界（不得当成已通过）

- **未做真机验证**：只在专用模拟器（API33/API36）上跑；真机、Android 16、TalkBack、低电量/重启/权限撤销端到端未做（V01、V05）。
- **未做真实 AI/OCR**：A31 的授权边界用**假模型 + 真实执行层**验证；真实模型误调用、真实 OCR 识别准确率、服务端状态与费用未验（V02）。
- **未做真实用户档案与七天观察**：复习优先级、使用负担、跨日迁移表现未验（V08）。
- **未做性能分位测量**：A39 修了迁移时机，但长档案启动/搜索/保存的分位耗时与内存未测；备份 `data.json` 的 32MiB 上限未放宽（V06）。
- **A18 设备层未跑**：份额层减量只有 JVM 规则回归与生成路径的用例，三种日型（近程/全程/实时顺延）的真实排程结果没有在设备上核对。
- **A14 只修了已定位的两处**：全库学科审定、教材版本与页码定位仍未做（V04）。
- **A39 未加资料行字节上限**：单份资料一行仍可达 600–800KB（超聊天行 512KB 护栏），本轮未加写前字节上限。
- **A05/A06/A08/A30/A36/A39 的复核结论是"已修 + 有回归"**：其中 A05 的跨日/同日重做与 A39 的迁移幂等只到规则层与设备层的合成场景，未做长周期真实使用。
- 模拟器、合成环境的结果都不扩大为真机结论。

## 五、在飞任务

无。6 个只读定位/复核子代理全部已结束；主会话无后台构建或设备任务。

## 六、工作树保护

未归属的既有改动一律保留原样，未暂存、未提交、未清理：
`requirements/evidence/intensive-20261021/audit-table.{json,md}`、
`requirements/ai-ui-comfort/evidence/*.png`、`requirements/comprehensive-review-20261022/**`、
`requirements/prompt-*/**`、`requirements/project-audit-20261023/`、`requirements/startup-review-20261024/**`、
`requirements/reliability-20261031/receipts/**`。
未建 clone、镜像、worktree 或本地副本；构建输出留在仓库 `build/` 与 `app/build/`。

## 七、Git 备份

| 项 | 值 |
|---|---|
| 分支 | `task/audit-fix-20261102` |
| 本轮提交 | `91f1f55` 实现改动 → `0cd8aa5` 回归用例 → `8fec4ff` 题稿修订 → `85a9e28` 文档收口 |
| 收口 HEAD | `85a9e28f58040eb5859e46e61952620d649e4da0` |
| 远端 SHA | `git ls-remote origin refs/heads/task/audit-fix-20261102` → `85a9e28f58040eb5859e46e61952620d649e4da0`（与本地一致） |
| 推送结果 | `953ff1a..85a9e28  task/audit-fix-20261102 -> task/audit-fix-20261102`（推送成功） |
| 仓库检查 | `tools/check_repository_hygiene.py` errors 0 / missing 0；`tools/git_backup_check.py` problems 0 |
| 构建环境 | JDK Temurin 17.0.20.101-hotspot、Gradle 8.11.1（wrapper）、Windows 11 |
| 设备环境 | 私有 ADB 端口 5039；API33 `yanxu-parallel-core-20261031-api33`、API36 `yanxu-parallel-core-20261031-api36` |

Git 备份不等于已测试交付，更不等于已发布；学习数据的设备外备份仍需用户主动导出。

## 八、接手第一步

1. `git status --short` 与 `git log -4 --oneline`：确认本轮四批提交都在，`requirements/evidence/intensive-20261021/audit-table.*` 等未归属改动仍原样未提交。
2. 复算 JVM 数字：`python -X utf8 build/parallel-core-20261031/recount_tests.py app/build/test-results/testDebugUnitTest`，期望 `classes=111 read=897 passed=897 failed=0 skipped=0 omitted=0`。
3. 复跑题库审计：`python -X utf8 tools/audit_h6_quizzes.py`（期望退出码 0、重复题干 0 处）与 `python -X utf8 tools/check_phase2_ledger.py phase2-rewrite-16`。
4. 若要补设备证据：先 `python tools/check_repository_hygiene.py` 与 `python tools/git_backup_check.py`，再用 `build/audit-fix-20261102/run_device_tests.py` 在归属名匹配的模拟器上跑；不要在真实手机上跑破坏性用例。
5. 若要继续修剩余项：优先是 A18 的设备层核对与 A39 的资料行字节上限；A05 的会话身份还需覆盖"同会话连点后清草稿/清辅助标记"的设备断言。
