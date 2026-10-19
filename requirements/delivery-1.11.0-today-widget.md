# 研序 1.11.0：桌面今日卡片

日期：2026-10-19。版本：**1.11.0 / versionCode 30**（由 1.10.0 / 29 递增）。基线：`main` 提交 `f5811a2` 之前为 `0f8f096`。只做冻结清单内 C29，未新增范围。

## 1. 本批完成

| ID | 状态 | 入口 | 实际行为 | 验证与限制 |
|---|---|---|---|---|
| C29 | **完成（受限于未放置桌面）** | Android 桌面小组件“研序 · 今天”；我的 → 显示与提醒 → 桌面卡片遮挡 | 显示当前计时任务或今天计划内最早任务、科目/材料/分钟/状态；点击打开同一 taskId 并自动调用 `startTimer`（同任务重复点击不重开会话）；无任务时不编造内容；可在“我的”里遮挡标题与材料，只显示“学习安排”；`updatePeriodMillis=30分钟`，App 前台/开始/暂停/切任务时主动刷新 | `WidgetTodayTest` 5 项：最早任务、计时任务优先、隐私遮挡、计划外任务不显示、空日不编造；设备 `dumpsys appwidget` 已注册 Provider（min 250×110dp）。**未把组件放到桌面，所以 RemoteViews 实际渲染与点击未验证** |

实现要点：

- `TodayWidgetProvider` 用 `goAsync()` + IO 读取真实 snapshot，再 `updateAppWidget`；Provider 不持有任务副本，任务身份仍是 `LearningTask.id`。
- 桌面点击是主动学习入口：`MainActivity` 接收 `widgetTask`，`YanXuRoot` 在已登录且任务存在时只消费一次，调用 `vm.startTimer(task)` 并导航到任务页；同任务再次点击由 `startTimer` 的空操作保证不重开、不重复累计。
- 隐私开关只影响卡片标题/材料，不影响入口；没有把成绩或聊天内容放进卡片。
- 未承诺小组件实时刷新；系统可能延迟，任务以 App 内状态为准。

## 2. 状态更新（64 条）

- 完成且验证：**13 条** — F01 F02 F05 F08 C02 C12 C24 C28 C29 C33 C36 C38 C44。
- 部分实现：**7 条** — F09 C06 C14 C21 C25 C42 C46。
- 未实现：**18 条** — F04 C04 C10 C11 C15 C16 C22 C23 C27 C31 C32 C34 C35 C37 C43 C50 C56 C62。
- 前批 26 条复用；6 条否决保持不做。

## 3. 检查与构建

| 检查 | 结果 |
|---|---|
| 全量 JVM 单测 | **322 / 322 通过，0 失败，0 跳过**（36 个测试类） |
| 新增 | `WidgetTodayTest` 5 项 |
| `:app:assembleRelease` | 通过；`lintVitalRelease` 通过 |
| 安装 | release 1.11.0 安装到 `yanxu-audit172`（API 33）并启动；`dumpsys` 显示 versionCode 30 / versionName 1.11.0 |
| Provider 注册 | `dumpsys appwidget` 列出 `cn.yanxu.study.ui.TodayWidgetProvider`，`updatePeriodMillis=1800000`、`resizeMode=3` |
| 未执行 | 未把组件放到桌面，RemoteViews 渲染/点击未验证；instrumented 未重跑；升级/重启/ZIP/TalkBack/大字号/横屏/真机/Android 16 未验证 |

## 4. 安装包

- APK：`F:\学习app\dist\YanXu.apk`，18,339,746 字节，SHA-256 `b19250e68acba2a235c8a3cc81edea3e9eb285b89f3b89b8d9b29635a7b927bd`。
- 证书：`androiddebugkey`，SHA-256 `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`。
- `dist/manifest.json` 的 `sourceCommit`：`f5811a27f550318d9f805bfd6ba7b88448129466`；APK 不入 Git。

## 5. 真实剩余

18 条未实现：`F04 C04 C10 C11 C15 C16 C22 C23 C27 C31 C32 C34 C35 C37 C43 C50 C56 C62`；7 条部分实现：`F09 C06 C14 C21 C25 C42 C46`。F09 仍缺 C37 整卷联动与权限撤销/重启等系统入口验证；C29 已补上桌面入口。

## 6. Git

- 分支 `main`；本批代码提交 `f5811a27f550318d9f805bfd6ba7b88448129466`。
- 文档/发行提交与远端核对见最终回复；失败时保留本地提交并如实注明。
