# 研序 1.9.0：蒙对标记、考前篮子与课表感知提醒

日期：2026-10-19。版本：**1.9.0 / versionCode 28**（由 1.8.0 / 27 递增）。基线：`main` 提交 `564e0d1` 之前为 `3d1e1c7`。本批只做已纳入清单内的功能，未新增范围，未恢复任何否决项。

## 1. 本批完成

| ID | 入口 | 实际行为 | 存储/备份 | 验证与限制 |
|---|---|---|---|---|
| F05 | 任务页 → 5 题小测，每题下方 | 作答时可轻点“这题不确定 / 有蒙的成分”；草稿、提交、重开、历史都保留标记；客观正确率不变，`independence` 至少降为 1（借助提示/资料），不把蒙对算独立掌握证据；同次提交仍只记一次 | `QuizDraft.guessFlags`、`QuizResult.guessFlags`，随现有 `PracticeAttempt.comment` 的 `YanXu-quiz` JSON 进入 ZIP；旧记录缺字段按 null 兼容 | JVM `GuessMarkerTest` 4 项：得分不变、独立度降级、旧 JSON 兼容、往返保存；重开草稿与提交路径已接。设备未逐题点验 |
| C24 | 复盘 → 错题与复习 → 错题本 → “考前篮子” | 按章节/错因/可用时间从**已有未会错题**选一小组，可逐题取消；自动选择排除已会；主动勾选已会题标注“仅回看”，不计入连续答对；不生成新任务卷、不默认追加每日必做；篮子可保存/删除/直接开始复习 | `exam-baskets` 辅助记录（含 wrongIds、章节、错因、分钟数）；删除篮子不改错题和任务 | JVM `ExamBasketTest` 4 项：已会排除、时长与题数、空池不补题、篮子保留仅回看；设备未点验弹窗 |
| C28 | 我的 → 显示与提醒 → “按真实课表避开上课与静默时段” | 读取真实课程与当前计划，避开课程前后 15 分钟和 22:30–07:00；只在有计划内任务/到期复习时通知；内容只统计当前计划，不展示未排内容；WorkManager 单次链式续排，重复打开 App 用 `KEEP/REPLACE` 去重，不重复延期；检查通知权限，明确“系统后台限制可能更晚，不承诺准时” | DataStore 偏好 `scheduleAwareReminders` + `schedule-reminder` 本地 nextAt；不写学习记录，不进入 ZIP | JVM `ReminderPolicyTest` 4 项：顺延次日、避开课程+缓冲、静默时段、只统计计划内任务；设备未点验开关与通知 |

## 2. 状态更新（64 条）

- 完成且验证：**11 条** — F01 F02 F05 F08 C02 C12 C24 C28 C33 C36 C38。
- 部分实现：**5 条** — F09 C06 C14 C25 C42。
- 未实现：**22 条** — F04 C04 C10 C11 C15 C16 C21 C22 C23 C27 C29 C31 C32 C34 C35 C37 C43 C44 C46 C50 C56 C62。
- 前批 26 条复用，未在本版重跑完整验收；6 条否决保持不做。

## 3. 检查与构建

| 检查 | 结果 |
|---|---|
| 全量 JVM 单测 | **314 / 314 通过，0 失败，0 跳过**（34 个测试类） |
| 新增测试 | `GuessMarkerTest` 4、`ExamBasketTest` 4、`ReminderPolicyTest` 4 |
| `:app:assembleRelease` | 通过；`lintVitalRelease` 通过 |
| 安装核对 | release 1.9.0 安装到隔离 AVD `yanxu-audit172`（API 33）并启动；`dumpsys` 显示 versionCode 28 / versionName 1.9.0 |
| 未执行 | 本版未重跑 instrumented；设备未逐项点验 F05/C24/C28 新 UI（AVD 被上轮 connected 测试清空后停在引导页）；升级/重启/ZIP/TalkBack/大字号/横屏/真机/Android 16 未验证 |

上轮 connected `NavigationTest` 仍为 1/1 失败：fixture 期待 `kind=="理解"`，当前 `FoundationHorizon` 生成 `kind=="基础"`。断言未删除、未跳过，也未算本版通过。

## 4. 安装包

- APK：`F:\学习app\dist\YanXu.apk`，18,304,112 字节，SHA-256 `e7e4fca5f96968cdf9af8517cfabaa3f1b7fd0c97e76d3afdd110afef0824f37`。
- 证书：`androiddebugkey`，SHA-256 `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`（与 1.6.0/1.7.17/1.8.0 相同）。
- `dist/manifest.json` 的 `sourceCommit` 为 `564e0d1f5887afa9c62b7a236a3132cd728104a0`；APK 不入 Git。

## 5. 真实剩余与建议

下一批优先补 F09 的剩余联动（C29 桌面卡片、C37 整卷、C59 与本版提醒的统一会话源），再做 C21 多题拆分、C43 快捷追问、C46 批量归档、C44 纠错词典入口，形成 F01 周围完整闭环；随后按 P1 做 F04 纸书回访、C10 隐私遮挡、C11 起点校准、C15 换科、C16 整块保护、C22 打印、C23 语境词汇、C27 C++ 追踪、C31 图解、C32 英语证据、C34 目录索引、C35 高数图、C50 查找、C56 挡期、C62 公式速查。

## 6. Git

- 分支 `main`；本批代码提交 `564e0d1f5887afa9c62b7a236a3132cd728104a0`。
- 文档/发行提交与远端核对见最终回复；推送失败时保留本地提交并如实注明。
