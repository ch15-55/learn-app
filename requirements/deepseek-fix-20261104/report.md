# 研序 deepseek-fix-20261104 修复报告

日期：2026-11-04（Asia/Shanghai）｜仓库：https://github.com/ch15-55/learn-app.git｜目录：`F:\学习app`
分支：`task/deepseek-fix-20261104`｜基点：`3d0c3f6edd99265582aede127bef7279e6704f9e`

## 0. 交付状态

本轮实际执行了证据复核、内容修复、签名配置整改、JVM 全量、Release/测试包重建、API33 模拟器设备回归、SAF 旅程、覆盖安装读回和近上限性能采集。**没有**改 `dist/`、没有推 main、没有建 Tag/Release；C1 是**待交付候选**，不是正式发布。

- 生产候选 C1：`cn.yanxu.study` 2.0.33/76，**20,852,618 字节**，SHA-256 `615aa0855b5c3ca3bd1926f9f13b05daf95fee20e57fc2cf0808bcecfeb59e92`；非 debuggable；证书仍为 `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`；v2/v3 有效。
- 测试 APK：`cn.yanxu.study.test`，**2,186,745 字节**，SHA-256 `803c361ca062c0b960968820aae1abbf1198fc9a40c188f23c05f31f8c27ff1c`；同一证书。
- 装机：API33 专用 AVD `yanxu-deepseek-fix-20261104-api33` 的 `base.apk` SHA-256 与 C1 逐字一致。
- Git 备份、已测试候选和正式发布三者分别记录；Git 分支与远端 SHA 以最终回执为准。

## 1. CHANGED（实际修改与理由）

### EV-01 当前计划 5 项无题稿 / 基础与二轮缺口

- 当前默认计划（2026-11-04 自然日）中 5 个 `#keep` 任务：`math-049#0#keep`×2、`cs-108#0#keep`×2、`math-057#0#keep`×1。它们原先落到 `no_paper`。
- 新增 3 份五题卷（`h6:math-049#0#keep`、`h6:cs-108#0#keep`、`h6:math-057#0#keep`）：
  - 每卷 5 题、4 个互异选项、答案在范围内、每题 `coversCurrent=true`；
  - 至少 1 道应用题、至少 1 道基础题；
  - 题干、选项、解析与现有基础/二轮卷不重复；内容分别限定在行列式、操作系统概念与系统调用、随机事件与概率；
  - `reviewStatus` 保持 `pending`，没有批量改成通过。
- 没有补通用题、没有改分母、没有隐藏任务、没有把 13 个词汇待记录任务算成通过。
- **基础/二轮剩余缺口**：本轮只补当前计划这 3 个单元（覆盖 5 个任务）；历史投影 293 个已排基础单元缺 96、306 个全部基础缺 102、167 个二轮缺 66 仍按原样保留，未宣称全库闭合。

### EV-02 25 份不可达 `r6:` 历史卷

- 运行目录原 514 卷中有 25 卷 `taskId` 为 `r6:2026-10-18..24:*`，`unitId` 也不是 `h6:` 形式，当前匹配器永远无法命中。
- 处理：把这 25 卷**原样迁入** `app/src/main/assets/archive/horizon_task_quizzes_r6_archive.json`，保留原 `taskId`、`unitId`、题面、选项、答案、解析和五题结构；运行时不再加载该归档。没有把 `r6:` 批量替换成 `h6:` 绕过范围检查。
- 运行时卷数 514 → **492**，题数 2570 → **2460**；归档 25 卷 / 125 题单独保留。
- 与 HEAD 逐卷逐题比对：`horizonRemoved` 恰好 25 个 r6 单元，`horizonAdded` 恰好 3 个新 `#keep` 单元，`horizonChanged` 0；没有其他改动（证据 `build/deepseek-fix-20261104/content-diff.json`）。

### EV-03 通用库跨学科重复题

- `math-050-c3` 原为 FIFO 三页框/四页框缺页题，与 `cs-114-c3` 逐字相同，属矩阵与逆矩阵节点里的操作系统题。
- 只替换 `math-050-c3`：新题“A、B 均为 2 阶可逆矩阵，下列结论一定成立的是”，正确项为 `AB 一定可逆`，含 A+B、A−B、A²+B² 三个可复算反例；`cs-114-c3` 的 FIFO 题保留不动。
- 运行时逐字重复题干 = **0**；通用库仍 150 节点 / 1500 题。
- 只做结构审计、人工抽检与本轮新题独立核验；没有教材逐题审定，`reviewStatus` 仍全 `pending`，不写成学科验收通过。

### EV-07 答案位置偏差

- 实测 3960 道运行时题（492×5 + 150×10）中，55 道被识别为选项顺序敏感（“以上/上述/前者/后者/选项顺序”或选项自带 A./B. 前缀），保持原序；其余题在**新建/换绑 binding 时**生成一次稳定选项排列。
- 排列种子 = `taskId + assessmentId`，绑定后写入 `TaskQuizBinding`；返回、切页、进程恢复都读同一份 binding，顺序不会乱变；已有 binding 不重排；历史 `QuizResult` 自带题面快照，不重写。
- 选项内容集合与正确选项文本保持（`stableKey` 逐题相等）；多选答案按下标重映射并按集合判分；草稿/提交/成绩的身份口径沿用既有 `orderedSeal`/`sameOrderedPaper`。
- 没有机械改正确答案下标，也没有为每任务预备多套卷。

### EV-04 签名配置

- 删除 `app/build.gradle.kts` 中的明文 `storePassword="android"`、`keyPassword="android"`、`keyAlias="androiddebugkey"` 与私人默认路径。
- 改为只读本机环境变量 `YANXU_KEYSTORE`、`YANXU_KEYSTORE_PASSWORD`、`YANXU_KEY_ALIAS`、`YANXU_KEY_PASSWORD`；缺任何一项时，`assembleRelease`/`validateSigningRelease` 在配置阶段**明确失败**并列出缺项，不静默退回其他密钥。
- 仍使用原证书（证书 SHA-256 不变），没有生成新证书、没有改调试密钥、没有把换证书冒充修复。
- 正式签名轮换与更新兼容**未执行**：如需新签名，要先按 Android 官方文档核实轮换/迁移方式并取得明确授权；本轮没有改变现有用户更新链。

### 其他

- `TaskScopes.roundOf`：默认计划把二轮巩固块标成 `kind=二轮`，内容单元却是 `#keep`；按声明单元把 `#keep` 统一归为 `二轮巩固`，使默认计划与全程计划对同一内容单元领同一份卷。普通 `#r2` 仍为 `二轮`。
- `app/build.gradle.kts` 的 `testOptions`：仅在显式传 `-Dyanxu.evidenceRoot` 时把证据根路径转发给测试 JVM；默认行为不变。T-07 的既有输出路径修复因此可用，本轮 tracked `audit-table.json/.md` 字节与 HEAD 完全相同。
- `CeFix20261103JourneyDeviceTest.downloads()`：T-04 修复。Android 13 DocumentsUI 的 “Save to” 抽屉没有 `roots_list` 祖先时，改为限定 `documentsui` 包定位可见的 Downloads 行；业务断言不变。第一次运行在 `bottom("我的")` 遇到 transient “No compose hierarchies”，保留失败；第二次 `mat-2` 全通过。
- 新增纯 JVM 回归 `DeepFix20261104RuleTest`（内容、轮次、选项排列、多选映射、顺序敏感题、归档身份、math-050 替换）。
- 新增设备回归 `DeepFix20261104QuizBindingDeviceTest`（5 个 keep 任务走生产配卷入口、重开 DB、错节点/错轮次反例）和 `DeepFix20261104AdaptationDeviceTest`（2× 字号/横屏/小屏滚动与真实点击）。
- **未修改** `BackupManager.kt`：其归属仍在 acceptance-20261102 线，本轮没有明确接管；EV-05 只做只读归因与同设备性能采集，没有改实现。

## 2. VALIDATION（实际执行与结果）

### 2.1 内容

| 检查 | 结果 |
|---|---|
| 运行时卷/题 | 492 / 2460（原 514 / 2570） |
| 归档 | 25 卷 / 125 题，全部 r6 原身份 |
| 通用库 | 150 节点 / 1500 题 |
| 新补 `#keep` 卷 | 3 卷 / 15 题，全部五题、4 选项、答案合法、coversCurrent |
| 运行时逐字重复题干 | 0 |
| math-050-c3 | 已换矩阵/逆矩阵题；cs-114-c3 FIFO 保留 |
| 与 HEAD 改动范围 | 移除恰好 25 个 r6、增加恰好 3 个 keep、其他 horizon 0 改动；generic 仅 math-050-c3 |
| 独立复算 | `verify_content_round.py` 自测 3/3，正式复算 issues=0 |

### 2.2 JVM / 构建 / lint

| 检查 | 结果 |
|---|---|
| JVM | 116 XML / 116 编译顶层 Test 类 / **949 例**；失败 0、错误 0、跳过 0、遗漏 0 |
| 独立复算 | `recount_junit.py` 自测 3/3，正式复算与 XML 一致 |
| Release 构建 | `:app:assembleRelease :app:assembleReleaseAndroidTest --rerun-tasks`，65 任务首次因测试源码编译失败；修正测试 import 后 46 任务 `assembleReleaseAndroidTest` 成功；生产 APK 在测试包重建前后 SHA 不变 |
| lint | 本轮未重跑全量 lint；沿用评测线的 0 Error / 59 Warning / 2 Hint，不把旧 lint 结果当新候选 lint |
| tracked audit-table | 工作区 blob 与 HEAD 相同；测试输出写到 `build/deepseek-fix-20261104/root/evidence/` |

### 2.3 APK 身份与 dist 对照

| 对象 | 版本 | 字节 | SHA-256 |
|---|---|---:|---|
| C1 生产 `app-release.apk` | 2.0.33/76 | 20,852,618 | `615aa085…` |
| C1 测试 APK | release androidTest | 2,186,745 | `803c361c…` |
| `dist/YanXu.apk`（未改） | 2.0.33/76 | 20,843,524 | `3f7811d3…` |

- C1 与 dist：207 vs 206 条目；197 个公共业务条目相同；差异为 9 项：`CERT.RSA`、`CERT.SF`、`MANIFEST.MF`、`version-control-info.textproto`、`assets/dexopt/baseline.prof`、`assets/horizon_task_quizzes.json`、`assets/task_quizzes.json`、`classes2.dex`、`classes3.dex`；新增 `assets/archive/horizon_task_quizzes_r6_archive.json`。这是本轮内容和代码改动的预期差异，不称“纯重建同字节”。
- 生产/测试 APK 均 `cn.yanxu.study` / minSdk26 / targetSdk36 / 非 debuggable；v2/v3 有效；证书 `aeed2376…`。

### 2.4 设备回归（API33）

设备：`yanxu-deepseek-fix-20261104-api33`，API33 / Android 13，`sdk_gphone64_x86_64`，时区 Asia/Shanghai，自然日期 2026-11-04 19:30 CST；**不是真机，不是 API36**。未拨系统时钟。

| 项 | 结果 | 证据 |
|---|---|---|
| 当前默认计划自然日覆盖 | 一次扫描 **131 任务 / 118 绑定 / 13 词汇待记录 / 0 无题稿 / 0 范围错误**；配卷设备测试另一次 **130 / 117 / 13 / 0 / 0**；5 个 keep 任务全部 5 题、binding 单元一致、重开 DB 稳定 | `device/quiz-coverage-1104.txt`、`device/deepfix-quiz-binding-2.json`、`device/quiz-binding-2.txt` |
| 错节点/错轮次反例 | 错节点 → NO_SCOPE；错轮次/错单元 → NO_PAPER；均无 binding | `device/deepfix-quiz-binding-2.json`（测试代码断言） |
| 选项排列 | 新 keep 卷绑定题与目录卷 id/题干一致、`stableKey` 逐题相等、至少一题选项顺序变化；重开 DB 不变 | 同上 + JVM `DeepFix20261104RuleTest` |
| 2× 字号 | 通过：滚动后“本步小测”完整可见、不被底部操作栏遮住；“填结果”可点 | `device/adaptation-1.txt` |
| 横屏 | **测试工具失败**：旋转未生效（1080x2138 仍竖屏）；未发现生产 UI 的持续遮挡，未改 UI | `device/adaptation-1.txt` |
| 小屏 360×640dp | **测试工具失败**：`wm size` 后 “No compose hierarchies”；保留失败；未改 UI | `device/adaptation-1.txt` |
| T-04 SAF | `material` 第一次 transient no-Compose；第二次 **5/5 步通过**：资料导入/搜索、真实 SAF 导出、恢复前临时差异、真实 SAF 预览/恢复、计时暂停；导出 ZIP 的条目/校验清单由测试独立读取 | `device/journey-material-2.txt`、`device/journey-material-mat-2/` |
| 覆盖安装 | dist 2.0.33 → C1 `install -r`；firstInstallTime 19:54:03 不变、lastUpdate 19:54:31；装机 base.apk SHA 与 C1 相同；8 类学习数据 + 缺项反例读回通过 | `device/upgrade-seed-3.txt`、`device/upgrade-read-2.txt` |
| 旧版 2.0.25→2.0.33 | **未完成**：测试 APK 在 2.0.25 上 `NoSuchMethodError: getVersionIndex`；没有用 2.0.25 结果冒充升级证据 | `device/upgrade-seed-1.txt`、`device/upgrade-seed-2.txt` |
| T-06 入口库存 | **未执行**：截图夹具的 before 分支仍点旧标签「编辑目标与规划规则」（当前为「目标与学习规则」），未生成 `ui-entry-fixture-full.json`；9 个入口测试仍为未执行，不计 App 失败 | `device/ui-entry-baseline.txt`、`device/ui-entry-before-phase.txt` |

### 2.5 性能（C1，API33，近上限档案）

同一设备/API/档案/采样方法，3 预热 + 30 正式：

| 场景 | 尝试/成功/失败/遗漏 | p50 | p95 |
|---|---:|---:|---:|
| 仓库搜索（同步段） | 30/30/0/0 | 592ms | 624ms |
| 保存后 ViewModel 状态可见 | 30/30/0/0 | 3651ms | 3753ms |
| 备份导出+预览+恢复 | 30/30/0/0 | 5534ms | 6188ms |
| 备份 export | 30/30 | 1307ms | 1411ms |
| 备份 preview | 30/30 | 359ms | 388ms |
| 备份 restore | 30/30 | 2605ms | 2927ms |

- 内存：备份恢复峰值 Java 已用堆 **196,146,616B**；PSS **252,383KB**；`data.json` **18,344,092B**。采样最大值，不是系统精确峰值；本轮 **没有复现 OOM**。该峰值约为 API33 同镜像 growth limit 201,326,592B 的 97.4%，EV-05 风险仍在。
- 与评测线的 356/374、1873/2143、3402/3729 不是同一次设备运行，不能直接比较；本轮没有把旧数值继承为新候选性能。
- 完整 235 项身份/3 个坏包/附件字节的备份套件**未在 C1 上重跑**；`BackupManager` 本轮未改，旧候选 30/30 证据不冒充新候选。

### 2.6 EV / T / U 状态

| 编号 | 状态 | 残留/说明 |
|---|---|---|
| EV-01 | **部分修复**：当前 5 个 keep 任务闭合；基础/二轮大盘缺口未闭合 | 96/102/66 仍保留；13 词汇待记录未算通过 |
| EV-02 | **已修复**：25 份 r6 卷归档，运行时 492 可匹配 | 归档文件保留原身份；不删历史题面 |
| EV-03 | **已修复（资产）**：math-050-c3 换矩阵题，cs-114-c3 保留 | 全库重复 0；教材审定仍未做 |
| EV-04 | **部分修复**：口令硬编码移除、缺项显式失败、原证书覆盖安装读回通过 | 未轮换正式签名；旧版 2.0.25 升级未完成 |
| EV-05 | **风险观察，未改**：C1 备份 30/30，峰值 97.4%，无 OOM | `BackupManager` 归属未接管；完整身份套件未重跑 |
| EV-06 | **部分验证**：2× 字号通过；横屏/小屏测试工具失败 | 未发现持续遮挡，未改生产 UI；残留工具问题 |
| EV-07 | **已修复**：绑定时稳定排列；顺序敏感题保持原序 | 已有 binding/历史快照不重写；55 道敏感题未重排 |
| T-01 | 环境处理：JDK17 显式使用 | 默认 JAVA_HOME 仍 JDK25，未改系统 |
| T-02 | 环境处理：`--no-daemon` + in-process | 沙箱 ACL 仍在 |
| T-03 | 环境处理：独立 LOCALAPPDATA | 类路径转运文件锁问题未改项目 |
| T-04 | **已通过（重试）**：SAF 真实旅程 5/5 | 第一次 transient no-Compose 保留 |
| T-05 | 部分：显式 `fixtureDate`、专用 AVD；备份套件未重跑 | 未删除设备归属保护 |
| T-06 | **仍阻塞**：旧标签 + 缺 baseline；9 入口未执行 | 未为转绿改旧断言 |
| T-07 | **已解决**：`yanxu.evidenceRoot` 转发；tracked audit-table 未改写 | 未重复实现已有修复 |
| U-01..U-09 | 未验 | 真机/OEM、API36、真实 DeepSeek/OCR、自然通知、TalkBack、旧版升级、完整入口库存、长期收益、全库教材审定 |

## 3. DONE / 边界与交接

- 本轮计划的自有生产修复、题稿、构建配置、JVM/设备回归与交付文档已落盘；详细文件清单、提交和远端 SHA 见 `handoff.md` 与 Git 回执。
- **不宣称**找全所有问题；不把模拟器/假模型/短期回归扩大为真机、真实服务或长期提分结论；不把 JVM 全绿当成题库学科正确性或学习价值。
- 历史评测的 3 个设备失败、1 个 SAF 阻塞、14 个 setup 早退、旧 CE-H01/R03 失败均保留在 `build/comprehensive-eval-20261104/` 与本轮日志中，没有删除或用后续成功抹掉。
- 原评测文档、失败证据、他线 4 份 tracked 修改、audit-table、四份 Acceptance 未跟踪测试均未覆盖、未代提交。
- 本轮未跑 API36；API36 结果不能从上一轮继承。
- `dist/` 未改，未创建 Tag/Release，未推 main；C1 只是待交付候选。
