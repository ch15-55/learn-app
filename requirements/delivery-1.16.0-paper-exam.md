# 研序 1.16.0：纸质整卷计时复盘

日期：2026-10-19。版本：**1.16.0 / versionCode 35**（由 1.15.0 / 34 递增）。基线：`main` 提交 `bf411d4` 之前为 `14ca647`。只做冻结清单内 C37。

## 1. 本批完成

| ID | 状态 | 入口 | 实际行为 | 验证 |
|---|---|---|---|---|
| C37 | **完成** | 复盘 → 考试记录 → “开始整卷限时复盘” | 用真实科目/来源/年份/总时长创建今天的“整卷”任务；复用同一学习计时与每日预算（先暂停其他计时才能开始）；按题组记耗时/得分，主观组默认标自评；结束写入考试记录 `限时模考`、任务标已完成，**不写掌握尝试、不绑定小测、不预测考研分数**；结束可继续拍错题/记错题 | JVM `PaperExamTest` 5 项；`PaperExamDeviceTest` 在 2 台 API33 模拟器通过（得分 25/30、考试记录、任务完成、无掌握尝试、无小测绑定）；第 3 台因环境移除应用包被记为失败，未冒充通过 |

实现要点：

- `engine/PaperExam.kt` 负责题组、分值、时长和自评标记校验；题组时长之和必须等于总时长。
- `data/PaperExamRepository.kt` 创建 `kind="整卷"` 的 `LearningTask`，计时仍由 `StudyTimerService` 提供；结束直接改任务状态，不走 `complete()`，因此不会产生掌握/复习记录。
- 结束记录 `MockExam(category="限时模考")`，失分原因来自题组；摘要明确“这是本次真实记录，不换算成考研预测分”。
- 主观题按组标 `selfScored`，展示时与客观组分开。

## 2. 状态更新（64 条）

- 完成且验证：**19 条** — F01 F02 F04 F05 F08 C02 C12 C15 C22 C23 C24 C28 C29 C33 C36 C37 C38 C43 C44。
- 部分实现：**7 条** — F09 C06 C14 C21 C25 C42 C46。
- 未实现：**12 条** — C04 C10 C11 C16 C27 C31 C32 C34 C35 C50 C56 C62。
- 前批 26 条复用；6 条否决保持不做。

## 3. 检查与构建

| 检查 | 结果 |
|---|---|
| 全量 JVM 单测 | **348 / 348 通过，0 失败，0 跳过**（42 个测试类） |
| 新增 JVM | `PaperExamTest` 5 项 |
| instrumented | 累计 **5 通过 / 1 失败**：PDF 3/3；整卷 2/3（第三台环境移除应用包，无 FATAL，记为失败） |
| `:app:assembleRelease` | 通过；`lintVitalRelease` 通过 |
| 安装 | release 1.16.0 安装到 `yanxu-audit172` 并启动；`dumpsys` 显示 versionCode 35 / versionName 1.16.0 |
| 未执行 | 真实纸笔整卷流程/打印机；旧 `NavigationTest` 既有失败未重跑/未计通过；升级/重启/ZIP/TalkBack/大字号/横屏/真机/Android 16 未验证 |

## 4. 安装包

- APK：`F:\学习app\dist\YanXu.apk`，18,438,045 字节，SHA-256 `c3085b366bb404c1f4c5e738817a7f559c649eece43e5183f5e40c6bfea1d7fe`。
- 证书：`androiddebugkey`，SHA-256 `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`。
- `dist/manifest.json` 的 `sourceCommit`：`bf411d43bde410ec588345a2bcf6fcfe95c1a19f`；APK 不入 Git。

## 5. 真实剩余

12 条未实现：`C04 C10 C11 C16 C27 C31 C32 C34 C35 C50 C56 C62`；7 条部分实现：`F09 C06 C14 C21 C25 C42 C46`。下一批优先 C10 隐私遮挡、C11 起点校准、C16 整块保护，再补 C27 C++ 追踪、C31 图解、C32 英语证据、C35 高数图、C34 目录索引、C50 查找、C56 挡期、C62 公式速查、C04 考试周。

## 6. Git

- 分支 `main`；本批代码提交 `bf411d43bde410ec588345a2bcf6fcfe95c1a19f`。
- 文档/发行提交与远端核对见最终回复。
