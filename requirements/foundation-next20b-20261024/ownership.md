# 本轮归属（foundation-next20b-20261024，2026-10-24）

本轮根会话：`task/foundation-next20b-20261024`（自 `task/foundation-quiz-first10` @ `0b27094` 开出）。
一条根会话一条分支；本轮**不**推 main，不建副本/worktree，不外迁 buildRoot。

## 一、我在本轮负责并可以改动的路径

| 路径 | 负责线 | 范围 |
|---|---|---|
| `requirements/foundation-next20b-20261024/` | 本轮 | 交接、欠账、归属、证据说明 |
| `tools/release_input_hash.py` | 本轮 | 指纹两侧行尾归一化 + 错误提交拒绝 |
| `tools/test_release_input_hash.py` | 本轮 | 上面这个工具的正反自测 |
| `tools/finalize_224_release.py` → `tools/finalize_release.py` | 本轮 | 发行收口工具参数化 + 幂等回归 |
| `tools/test_finalize_release.py` | 本轮 | 发行收口工具的回归检查（R1–R11，共 31 项；2026-10-24 改为按当前正式包自适配，不再写死上一版身份） |
| `app/src/main/assets/task_quizzes.json`、`app/src/main/assets/horizon_task_quizzes.json` | 本轮 | 只增不改地接入本轮新卷 |
| `app/src/test/**` 中与本轮题量/绑定直接相关的用例 | 本轮 | 题量常量与 20 单元绑定核对 |
| `app/src/androidTest/**` 中本轮新增的升级/绑定用例 | 本轮 | 升级读回三路径验收 |
| `app/build.gradle.kts` | 本轮 | 仅在确需升版时改版本号 |
| `VERSIONING.md`、`README.md` | 本轮 | 正式包段与正式包行 |
| `dist/manifest.json`、`dist/validation/<版本>/` | 本轮 | 发行清单与验证证据归档 |
| `build/foundation-next20b-20261024/` | 本轮 | 临时产物、探针输出、复算脚本，不提交 |

## 二、**不属于**本轮、不得提交/回退/隐藏的既有改动

以下文件在工作区里是**别的线**的改动。本轮只做「核实归属与提交状态」，不接管、不改写、不回退。

| 路径 | 归属线 | 登记位置 | 本轮处理 |
|---|---|---|---|
| `app/src/main/java/cn/yanxu/study/ui/Components.kt` | 设备兼容核验线 / 可用性线 | `requirements/device-compatibility-20261023/ownership.md`、`requirements/usability-20261024/ownership.md` | 见第三节 |
| `app/src/main/java/cn/yanxu/study/ui/TaskScreen.kt` | 可用性线 | `requirements/usability-20261024/ownership.md` | 见第三节 |
| `app/src/main/java/cn/yanxu/study/ui/TodayScreen.kt` | 可用性线 | `requirements/usability-20261024/ownership.md` | 见第三节 |
| `app/src/androidTest/java/cn/yanxu/study/NavigationTest.kt` | 设备兼容核验线 | `requirements/device-compatibility-20261023/ownership.md` | 见第三节 |
| `app/src/test/java/cn/yanxu/study/SubjectNamesTest.kt` | 设备兼容核验线 | `requirements/device-compatibility-20261023/ownership.md` | 见第三节 |
| `app/src/androidTest/java/cn/yanxu/study/UsabilityFlowDeviceTest.kt` | 可用性线 | `requirements/usability-20261024/ownership.md` | 见第三节 |
| `tools/check_device_compatibility.py`、`tools/test_device_compatibility.py` | 设备兼容核验线 | 同上 | 见第三节 |
| `requirements/device-compatibility-20261023/`、`requirements/device-evidence-hardening-20261024/`、`requirements/usability-20261024/` | 设备兼容核验线 / 证据加固线 | 同上 | 见第三节 |
| `requirements/ai-ui-comfort/`、`requirements/comprehensive-review-20261022/`、`requirements/project-audit-20261023/`、`requirements/prompt-*/` | 其他线 | 各自目录 | **未跟踪、不动、不提交**；不是产品输入，不影响 APK |
| `requirements/round2-first20-20261024/`、`drafts/task-quizzes/h6-*-r2-*`（20 份） | 二轮题稿线（`task/round2-first20-20261024`） | `requirements/round2-first20-20261024/ownership.md` | **未跟踪、不动、不提交**；该线只交独立题稿，明确不碰 `app/**`、资产、`dist/`、`VERSIONING.md`、`README.md` |
| `requirements/startup-review-20261024/`、`requirements/device-evidence-hardening-20261024/` | 启动复核线 / 证据加固线 | 各自目录 | **未跟踪、不动、不提交** |
| `F:/学习app-closure-integ2`、`F:/学习app-material-source` 两个 worktree | 其他线 | `git worktree list` | 不动、不删、不改 |

## 三、对「他线未提交改动」的核实结论（2026-10-24 实查）

逐项比对工作区文件内容与归属线提交内容（行尾归一化后逐字比较，脚本
`build/foundation-next20b-20261024/check_wip_ownership.py`，可复算）：

- 工作区那 16 个文件（6 个产品/测试文件 + 2 个工具 + 8 个需求文档）与
  **`task/device-compatibility-20261023` 的提交 `b4bfdea`** 内容**逐字一致**：
  一致 16 个、不同 0 个、只在工作区 0 个、只在该提交 0 个。
- `b4bfdea` 已推送到 `origin/task/device-compatibility-20261023`。
- 也就是说：这些改动**已由归属线提交并推送**，只是共享检出当时停在本轮分支上、
  没把那次提交吸收进来 —— 上一轮 2.0.24 候选包因此带上了「本分支未提交」的产品输入，
  发行来源无法由已提交输入还原。

**本轮的处理**：以合并提交 `955e3a7`（父提交 `0b27094` + `b4bfdea`）把那次提交吸收进本分支。
合并用 `git merge-tree` 先在内存里试算（无冲突），再用临时索引建树、
`git read-tree` 只改索引不改工作区 —— 他线工作区文件内容未被改写。
合并后 `--verify-commit HEAD` 的 `checked=214 / mismatchCount=0`，
release / unit / device 三组工作区指纹与提交态指纹**完全相等**。

## 四、口径说明

- 上一轮的 123 / 117 / 86 只是基线；本轮重新复算，不沿用、不相减推导。
- 上一轮的「升级读回偶发失败」只支持「首轮失败、后续未复现」；本轮不写成已根治。
- 上一轮的「进程/WAL 状态导致」是**假设**，不是定论；本轮要么拿证据定论，要么继续写「未定根因」。
