# 交接：审计修复轮 2026-11-02（第三轮：尾项修复与证据收口）

根会话 `mvs_2b46a7e03ea14e3080d6886d770b46df`；目录 `F:\学习app`；分支 `task/audit-fix-20261102`；origin `https://github.com/ch15-55/learn-app.git`。
接续基线 `cbde65253bf3d56e8a30f25f6f479b379054b352`（第二轮推送收口）。
第一轮基线 `1a70851cbca9b3bcf0de6d8150116257fc7bbbb5`；第一轮收口 `953ff1a08b8045f5b42d84cb0743077611f57f7e`；第二轮收口 `85a9e28f58040eb5859e46e61952620d649e4da0`。
逐项状态见 [issues.md](issues.md)；路径归属见 [ownership.md](ownership.md)。

本轮是**同日第三轮**：处理上一轮遗留的具体残留 —— A18 的三处真实调用链断接、A39 的容量契约、
设备证据的保存方式、覆盖升级的证据链，以及文档口径。

## 一、可复算结果

| 检查 | 命令 | 已读/期望/遗漏 | 通过/失败/跳过 |
|---|---|---|---|
| 全量 JVM | `.\gradlew.bat :app:testDebugUnitTest --offline --rerun-tasks` + `python -X utf8 build/parallel-core-20261031/recount_tests.py app/build/test-results/testDebugUnitTest` | **113 类 / 920 例 / 遗漏 0** | **920 / 0 / 0** |
| 本轮新增规则回归（A18） | `--tests cn.yanxu.study.engine.AuditFix20261102Round3Test` | 1 类 / 16 例 | 16 / 0 / 0 |
| 本轮新增容量契约（A39） | `--tests cn.yanxu.study.data.A39CapacityContractTest` | 1 类 / 7 例 | 7 / 0 / 0 |
| lint | `.\gradlew.bat :app:lintDebug --rerun-tasks` + `python -X utf8 build/audit-fix-20261102/count_lint.py` | 46 条诊断 | **0 错误 / 44 警告 / 2 提示**（本轮改动文件里的 lint 条数为 **0**；上一轮报的 57 条里含 12 条 `GradleDependency`「依赖可更新」提示，本次依赖检查未触发，故少 12 条，不是新增修复） |
| 题库内容审计 | `python -X utf8 tools/audit_h6_quizzes.py` | 514 份 / 2570 题 | 重复题干 0、长度泄答 0，退出码 0 |
| 仓库卫生 | `python -X utf8 tools/check_repository_hygiene.py` | 6 / 6 入口 | errors 0、missing 0 |
| 备份内容检查 | `python -X utf8 tools/git_backup_check.py` | 分批暂存实际字节 | problems 0 |

分母变化：第二轮 111 类 / 897 例 → 本轮 **113 类 / 920 例**（新增 2 个测试类、23 例）。

### 设备层（专用模拟器，私有 ADB 端口 5039）

| 设备 | AVD 名 | 用例 | 结果 |
|---|---|---|---|
| `127.0.0.1:5795`（API33 / Android 13） | `yanxu-parallel-core-20261031-api33` | `AuditFix20261102Round3ExamWeekDeviceTest` 3、`A39MaterialCapacityDeviceTest` 4、`AuditFix20261102Round2DeviceTest` 9、`PaperExamDeviceTest` 4、`PrintPdfDeviceTest` 1 | **21 / 21 通过，失败 0** |
| `127.0.0.1:5797`（API36 / **Android 16**） | `yanxu-parallel-core-20261031-api36` | 同上 | **20 / 21 通过，失败 1**（A17 课表提醒队列，见"未验与未闭环"） |

运行器：`python -X utf8 build/audit-fix-20261102/run_device_tests.py <serial> <avdName> <ClassName> ...`
（2026-11-02 第三轮已改：序列号清洗成 `127.0.0.1_5795`，日志落**普通文件**；输出带"已读/期望/遗漏"计数；
`--self-test` 跑正反自测）。

### 覆盖升级证据链（第三轮重建，旧包播种 → 覆盖安装候选 → 逐项读回）

脚本：`build/audit-fix-20261102/run_upgrade_evidence.py`；报告：`build/audit-fix-20261102/device-streams/upgrade-*.txt`。

| 步骤 | 断言 | API33 | API36 |
|---|---|---|---|
| 1 | `install -r -d` 旧包后，运行版本必须是 **2.0.31 / 74** | 通过 | 通过 |
| 2 | 旧包装机 base.apk 摘要 = `bf11e8fc…`（正式包 2.0.31） | 通过 | 通过 |
| 3 | **播种用例跑在旧包上**（用例内自断言版本），1/1 通过 | 通过 | 通过 |
| 4 | 播种后仍是旧包 | 通过 | 通过 |
| 5 | `install -r` 候选包（**不卸载、不清库**）后版本必须是 **2.0.33 / 76** | 通过 | 通过 |
| 6 | `firstInstallTime` 不变 | 通过 | 通过 |
| 7 | 装机 base.apk 摘要 = 候选包 SHA-256 | 通过 | 通过 |
| 8 | **读回用例跑在候选包上**（用例内自断言版本），1/1 通过 | 通过 | 通过 |

数据身份读回覆盖**八类**：任务、笔记草稿、小测绑定、试卷草稿、成绩、作答、错题订正、计时、附件文件；
并保留**缺项反例**（从没写过的那一项必须读不到）。

## 二、候选包身份（已测，未发布）

| 项 | 值 |
|---|---|
| 候选来源 | 工作树 = 本轮改动（提交见"Git 备份"） |
| release APK | `app/build/outputs/apk/release/app-release.apk`，**20,843,523 字节**，SHA-256 **`6cf9aad6808d171d7b2bf738ceac864940fb35cc5d02806e13b079de0efe5783`** |
| release 测试 APK | `app/build/outputs/apk/androidTest/release/app-release-androidTest.apk`，2,020,935 字节 |
| 包名与版本 | `cn.yanxu.study`，versionName `2.0.33`，versionCode `76`，minSdk 26 / targetSdk 36，**非 debuggable** |
| 签名 | apksigner 实测 v2、v3 有效；证书 SHA-256 `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`（与正式包 2.0.31 同一张证书，未换密钥） |
| 装机摘要 | 两台模拟器 `pm path` 拉出的 base.apk 摘要 = 候选包 SHA-256 ✓ |
| 正式包 | **未动**：`dist/YanXu.apk` 仍是 2.0.31/74（SHA-256 `bf11e8fc8298565489c3787f62b3b15bb81ca807ce73258c2650820d3f89c8b3`） |

**这不是正式发布**：未改 `dist/`、未创建 Release/Tag、未推 main。

> **构建工具注意（第三轮实测）**：本机 Gradle 的增量构建会**漏改动** —— `compileReleaseKotlin` 已重编，
> `dexBuilderRelease`/`assembleReleaseAndroidTest` 却仍报 `UP-TO-DATE`，产出**不含最新改动**的 APK。
> 本轮候选包是用 `--rerun-tasks` 强制重建出来的。**交付前必须核对 APK 的 SHA-256 与构建时间**，不能只看"BUILD SUCCESSFUL"。

## 三、本轮改了什么

1. **A18 真实调用链（三处断接）**
   - 新增 `engine/ExamLoadPolicy.kt`：考试周减量的**唯一分类口径**（复习族 / 新学族 / 已有记录 / 错题 / 保留时段 / 手工建的任务）。
   - `engine/FoundationHorizon.kt`：新增**当天新学总额度**（正常日等于当天剩余容量，任何路径都碰不到；考试周按系数缩减）+ 余量二次分配只用"当天分配里还没用完的份额"。
   - `engine/GentlePlanner.kt`：`Allocation.withExamFactor` 增加**支内保留额度**（混合支里到期复习/错题要占的那一份不打折）+ 考试周期间每支份额上限钉死在减量后的份额上。
   - `engine/LiveSchedule.kt`：按统一分类取不减量预算；当天已排分钟按**新学/复习分开记账**。
2. **A39 容量契约**（实测 → 明确上限 → 房间级验证）：单份 1.25MiB、总量 16MiB，与备份 `data.json` 的 32MiB 自洽；用户可见的份数与字数上限不变。
3. **设备证据保存方式**：序列号清洗成普通文件名；既有 12 条 NTFS 命名流按字节数与 SHA-256 核对后无损提取（原件保留）；记录器与提取器都有正反自测。
4. **覆盖升级证据链**：用例内自断言运行版本（播种必须在旧包、读回必须在候选包）；八类数据身份逐项读回 + 缺项反例；外部脚本核对安装顺序、firstInstallTime 与装机摘要。
5. **文档口径**：Android 16 模拟器已覆盖（未验的是**真机/OEM**）；A18 标**部分修复**；新增"工具问题 vs App 缺陷"对照表；V01–V08 按实际证据更新。

## 四、未验与未闭环（不得当成已通过）

- **A17 课表提醒队列：在 API36（Android 16）模拟器上稳定失败**（`AuditFix20261102Round2DeviceTest`："重建后只能有一个待执行的课表提醒任务" expected 1 but was 0）。**清空应用数据后仍复现**，API33 上通过 —— 上一轮 A17 的"重建后仍排上"在 Android 16 上**没有闭环**。本轮只做定位与如实记录，未改 `ScheduleAwareReminderWorker`（不在本轮尾项范围内）；机制疑似 worker 内部 `enqueueUniqueWork(REPLACE)` 取消自身那一支。
- **A18 仍是部分修复**：本轮闭环的是"排程引擎的份额口径 + 真实 Room 读回"这一层。真机上的减量体感、连续多日考试周的实际排程、减量对用户负担的影响仍未验（V01、V08）。
- **真机与 OEM**：未验。Android 16 **模拟器**已覆盖本轮所列用例；未验的是真机、厂商后台杀进程、系统级权限弹窗、厂商 ROM 省电策略。
- **真实 AI/OCR**：未验（V02）。A31 仍只用**假模型 + 真实执行层**。
- **性能分位**：未测（V06）。本轮只测出"一次性构造 500 份最大资料会 `OutOfMemoryError`"这一条边界；资料搜索、OCR 命中耗时、启动迁移耗时都未测。
- **学科内容**：全库审定与教材定位仍未做（V04）。
- **无障碍**：TalkBack 等未实测（V05）。
- 模拟器、合成环境的结果**不扩大为真机或真实服务结论**。

## 五、在飞任务

无。后台构建与设备任务全部结束；未派子代理。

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
| 本轮提交 | `5dc5ef0` 生产代码（A18 三处 + A39 容量契约）→ `efa63f4` 测试（16 + 7 例与升级版本断言）→ `5b496ac` 文档口径 → `（收尾）` 本交接的提交记录 |
| 收口 HEAD | 本轮最后一个提交（`git rev-parse HEAD`；交接文件本身在该提交里更新一次，故以 `git log -1` 为准） |
| 远端 SHA | `git ls-remote origin refs/heads/task/audit-fix-20261102` 与本地 HEAD 一致 ✓ |
| 推送结果 | `cbde652..5b496ac  task/audit-fix-20261102 -> task/audit-fix-20261102`（推送成功） |
| 仓库检查 | `tools/check_repository_hygiene.py` errors 0 / missing 0；`tools/git_backup_check.py` problems 0（分批暂存实际字节） |
| 构建环境 | JDK Temurin 17.0.20.101-hotspot、Gradle 8.11.1（wrapper）、Windows 11 |
| 设备环境 | 私有 ADB 端口 5039；API33 `yanxu-parallel-core-20261031-api33`、API36 `yanxu-parallel-core-20261031-api36` |

Git 备份不等于已测试交付，更不等于已发布；学习数据的设备外备份仍需用户主动导出。

## 八、接手第一步

1. `git status --short` 与 `git log -3 --oneline`：确认本轮提交都在，且未归属改动仍原样未提交。
2. 复算 JVM：`python -X utf8 build/parallel-core-20261031/recount_tests.py app/build/test-results/testDebugUnitTest`，期望 `classes=113 read=920 passed=920 failed=0 skipped=0 omitted=0`。
3. 复跑题库审计：`python -X utf8 tools/audit_h6_quizzes.py`（退出码 0、重复题干 0 处）与 `python -X utf8 tools/check_phase2_ledger.py phase2-rewrite-16`。
4. 要补设备证据：先 `python -X utf8 tools/check_repository_hygiene.py` 与 `python -X utf8 tools/git_backup_check.py`；再用 `build/audit-fix-20261102/run_device_tests.py` 在**归属名匹配**的模拟器上跑；**不要在真实手机上跑破坏性用例**。重建包时记得 `--rerun-tasks` 或核对 APK 的 SHA-256（见"构建工具注意"）。
5. 若要继续修剩余项：**优先 A17 提醒队列在 Android 16 上的重建丢失**（上一轮未闭环），其次 A18 的真机与长期观察。
