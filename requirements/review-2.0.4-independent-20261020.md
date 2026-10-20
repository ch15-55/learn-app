# 研序 2.0.4 独立验收记录（2026-10-20）

测试依据：`requirements/app-acceptance-standard.md`。本文只记录本次实际执行的命令与结果，未执行项单列，不以代码存在或编译成功替代验收。

## 1. 测试对象

| 项目 | 值 |
|---|---|
| 分支 / 提交 | `main` @ `a4b1292`（工作区另有未提交草稿，不属本轮） |
| 源码版本 | 2.0.4 / versionCode 47 |
| 被测 APK | `app-release.apk`，18,837,614 字节 |
| APK SHA-256 | `823ef9ac9d9a7ff4998a439f0f08ff253cd8e7fd35a9432cfd3203deba6edd97` |
| 测试 APK | `app-debug-androidTest.apk`，1,515,677 字节 |
| 设备 | `emulator-5566`，AVD `yanxu-independent203-review`，API 33，x86_64，合成数据 |
| 设备回归工具 | `tools/verify_204_release.py`（自带 AVD 归属与安装包哈希回验） |

说明：被测 APK 为本轮重新构建，与 `dist/YanXu.apk`（`3e1b8ef2…`，同日 08:18 构建）为同版本的两个二进制，`dist/manifest.json` 描述的是后者，本次未改写 manifest。

并发说明：09:09 开始测试时工作区无源码改动，构建与 JVM 测试对应提交 `a4b1292` 的原样快照。09:16–09:23 期间另一进程在同一工作区把版本改为 2.0.5 / code 48 并修改了 `TaskQuizPanel.kt`、`StudyViewModel.kt`、`TodayScreen.kt` 等 13 个文件。**本文结论仅适用于 `a4b1292` 的 2.0.4 二进制，不适用于当前未提交的 2.0.5 工作区。** 本文未提交他人改动。

## 2. 结果汇总

| 层级 | 执行 | 通过 | 失败 | 结论 |
|---|---:|---:|---:|---|
| JVM 单元测试 | 445 | 445 | 0 | 通过 |
| 2.0.4 定向设备回归（项目自定 6 套件） | 31 | 31 | 0 | 通过 |
| 全量设备测试（26 类） | 132 | 116 | 16 | 失败，需定性 |
| 冷启动基准（30 次） | 30 | — | — | p50 1499ms / p95 1666ms，达标 |

## 3. 已执行项

### 3.1 JVM 单元测试（A/C/G 逻辑层）

```
./gradlew :app:testDebugUnitTest --rerun
```
结果：63 个套件、445 个用例，0 失败 0 跳过。不加 `--rerun` 时任务为 UP-TO-DATE，属缓存命中，不计为执行。

### 3.2 2.0.4 定向设备回归（C/D 核心链路）

```
python tools/verify_204_release.py --apk <release> --tests <androidTest> --out _review/accept204-device-20261020
```

| 套件 | 用例 | 失败 |
|---|---:|---:|
| Regression204BoundaryTest | 11 | 0 |
| Regression204UiTest | 4 | 0 |
| Regression204QuizEvidenceTest | 4 | 0 |
| Acceptance1717UiTest#C61_toolUseCannotRemainIndependentQuizEvidence | 1 | 0 |
| Remediation203DeviceTest | 9 | 0 |
| Remediation203UiTest | 2 | 0 |

脚本末尾回拉设备内 base.apk 并比对 SHA-256，一致（`823ef9ac…`），测试期间安装包未被替换。

### 3.3 课程与题库数据（A/C）

| 脚本 | 结果 |
|---|---|
| `tools/verify_curriculum.py` | PASS：150 节点、DAG 无环、84 条完整日课、4 道诊断题 |
| `tools/audit_quiz_bank.py` | 通过：1,500 题覆盖 150/150；9,000 次抽样无违规；解析四段齐全；难度组合 150 节点一致 |

高频复用选项经复核均为数值答案（`2`/`3`/`1`），不构成质量问题。

### 3.4 冷启动（标准 §4）

连续 30 次 `force-stop` + `am start -W`，release 包，热设备冷进程：

| 指标 | 值 |
|---|---|
| min / p50 / p95 / max | 1430 / 1499 / 1666 / 1675 ms |
| 目标 | ≤5,000 ms |

### 3.5 构建与静态检查

`./gradlew :app:lintDebug :app:assembleRelease` 成功。Lint 0 Error、69 Warning（UseKtx 30、ApplySharedPref 15、GradleDependency 12、HardcodedText 4）。

## 4. 失败项与归属

### 4.1 夹具归属不符，非产品缺陷（10 例）

`Acceptance202CoreTest`（3）与 `Acceptance202DeviceTest`（7）在 fixture 中断言 AVD 名必须为 `yanxu-independent1717-delivery`，本次运行于 `yanxu-independent203-review`，全部在 fixture 阶段即失败：

```
org.junit.ComparisonFailure: expected:<yanxu-independent[1717-delivery]> but was:<yanxu-independent[203-review]>
```

属测试自身的归属保护，需在对应 AVD 上重跑，本次不计入产品结论。

### 4.2 历史 UI 测试与 2.0.4 实现漂移（未定性，4 类）

| 类 | 现象 | 初步判断 |
|---|---|---|
| TaskQuizDeviceTest | 提交后等待“用于本次自评”超时；重跑两次失败位置不同（一次连“做5道题”都未找到） | 不稳定 + 复盘流程与旧断言不符。截图证明首页确有“做5道题”入口 |
| Visual170DeviceTest | 找不到 `王道《2027年计算机网络考研复习指导》 · 网络体系结构与性能 · 小步1` | 任务标题/书目文案漂移 |
| ScheduleDeviceTest | 找不到“今天先读这一小段”（该文案在 `LocalMaterialPanel.kt:78` 存在） | 页面未呈现该面板，原因未定 |
| StudentVoiceDeviceTest | 点击后两个声音未变化、通知未打开 | 原因未定 |

### 4.3 草稿一致性失败（2 例，需复核）

`Deep177DeviceTest` 8 例中 2 例失败，其中一例由产品代码主动抛出：

```
java.lang.IllegalStateException: 这份草稿和当前小测不一致
  at cn.yanxu.study.data.TaskQuizzesKt$saveQuiz$2 (TaskQuizzes.kt:134)
```

该分支属 QUIZ05（旧草稿不能污染当前证据）的保护逻辑。是测试构造了合法的过期草稿、还是真实用户路径会触发，本次未定性，需专门复核。

### 4.4 进程崩溃（2 类未产生用例）

`Deep204UiTest`、`StudyFlowDeviceTest` 单独执行时报 `shortMsg=Process crashed`，crash buffer 无记录，`logcat -b crash` 为空。连续跑多个 UI 类后出现，单独复跑 `TaskQuizDeviceTest` 时未复现。倾向测试进程资源/状态问题，不作产品缺陷认定，但未定性。

## 5. 未执行项

| 标准条款 | 状态 | 原因 |
|---|---|---|
| E. 真实 AI 文字多轮 / 识题 / 课表 | 未执行 | 无用户授权的有效密钥，不借用其他凭据 |
| F. 真实锁屏管控与三次退出 | 未执行 | `phone_guard_smoke.py` 等脚本硬编码 `emulator-5554`，本次未启动该端口 AVD |
| G. 真实旧 APK 覆盖升级 | **未执行（原报通过无效）** | `Upgrade170DeviceTest`/`UpgradeContinuityDeviceTest` 依赖 `-e upgrade170 seed|verify` 两阶段参数，本次直接执行被 `Assume` 跳过（耗时 0.017s / 0.018s），未构成升级证据 |
| F. 真实重启后计时恢复 | **未执行（原报通过无效）** | `RebootTimerDeviceTest` 同样依赖 `-e rebootTimer` 分阶段与本机重启，本次被跳过（0.022s） |
| H. TalkBack / 2× 字号 / 横屏 | 未执行 | 需人工核对 |
| §4 点击反馈、1000 条记录保存/搜索 p95 | 未执行 | 需 UI 自动化与合成数据集，本次仅测冷启动 |

## 6. 放行判定

依据标准 §6，本次**不能**宣称 2.0.4 验收通过。可以成立的表述是：

> 2.0.4 定向回归（31 项）与全部 JVM 测试（445 项）通过，release 构建与版本一致性核实，题库与课程数据校验通过，冷启动达标；全量设备回归存在 16 项失败与 2 类崩溃，其中 10 项为 AVD 归属不符，6 项属历史测试与当前实现的漂移或未定性问题；真实 AI、真实覆盖升级、真实重启计时、锁屏管控与无障碍均未验收。

## 7. 后续动作（按优先级）

1. 复核 `TaskQuizzes.kt:134` 的“草稿与当前小测不一致”是否会在真实续答路径触发（影响 QUIZ03/05）。
2. 在 `yanxu-independent1717-delivery` 上重跑 `Acceptance202*`，补齐该 10 例结论。
3. 更新 `TaskQuizDeviceTest`、`Visual170DeviceTest`、`ScheduleDeviceTest` 的断言至 2.0.4 实际入口，或明确标注为历史归档、不再计入回归。
4. 为 `Upgrade170`/`RebootTimer` 补宿主分阶段执行脚本，避免“跳过”被统计成“通过”。
5. 核实 `Deep204UiTest`、`StudyFlowDeviceTest` 的进程崩溃：抓 `logcat` 主缓冲区与 `tombstone`。
6. 起 `emulator-5554` 的 `yanxu-test`，补跑管控与计时冒烟脚本。

## 8. 复现命令

```bash
export JAVA_HOME="C:/Program Files/Eclipse Adoptium/jdk-17.0.20.101-hotspot"
./gradlew :app:testDebugUnitTest --rerun
./gradlew :app:lintDebug :app:assembleRelease :app:assembleDebugAndroidTest
python tools/verify_204_release.py --apk <release.apk> --tests <androidTest.apk> --out _review/accept204-device-20261020
python tools/verify_curriculum.py && python tools/audit_quiz_bank.py
```

证据目录：`_review/accept204-device-20261020/`（各类原始 instrumentation 输出、`summary.json`、首页截图 `home.png`）。该目录已被 `.gitignore` 排除，不入库。

环境备注：`JAVA_HOME` 默认指向 JDK 25，Gradle 8.11.1 不支持，须显式切 JDK 17；`assembleDebugAndroidTest` 首次执行出现 Gradle 守护进程崩溃（`Daemon compilation failed: null`），重跑即通过，判为环境问题而非代码问题。
