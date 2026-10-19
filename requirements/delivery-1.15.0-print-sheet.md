# 研序 1.15.0：错题打印复习版

日期：2026-10-19。版本：**1.15.0 / versionCode 34**（由 1.14.0 / 33 递增）。基线：`main` 提交 `86cd012` 之前为 `82fdf45`。只做冻结清单内 C22。

## 1. 本批完成

| ID | 状态 | 入口 | 实际行为 | 验证 |
|---|---|---|---|---|
| C22 | **完成** | 复盘 → 错题本 → “打印复习版” | 从已有错题选最多 8 题；生成 A4 PDF：题目页含题面、可选题图（按用户确认的裁剪区域）、答题横线；答案/订正单独成页；没有订正时明确写“未记录”，不编造；公式以文本绘制，长图按页宽等比缩放，分页前检查剩余高度 | JVM `PrintSheetTest` 4 项；**instrumented `PrintPdfDeviceTest` 在 3 台 API33 模拟器通过**：PDF ≥2 页、首页渲染非空白 |

实现要点：

- `engine/PrintSheet.kt` 只负责选题、题面/来源/裁剪与答案分离，便于单测；`data/PrintPdf.kt` 用 `PdfDocument` + `StaticLayout` 排版。
- UI 通过系统 `CreateDocument("application/pdf")` 让用户选择保存位置，不写死路径；生成后提示文件大小和“答案在单独页”。
- 图片只取原题/订正角色，不含聊天或无关历史；打印内容完全来自本机记录。
- 没有新增多套任务卷，也不改变错题掌握状态。

## 2. 状态更新（64 条）

- 完成且验证：**18 条** — F01 F02 F04 F05 F08 C02 C12 C15 C22 C23 C24 C28 C29 C33 C36 C38 C43 C44。
- 部分实现：**7 条** — F09 C06 C14 C21 C25 C42 C46。
- 未实现：**13 条** — C04 C10 C11 C16 C27 C31 C32 C34 C35 C37 C50 C56 C62。
- 前批 26 条复用；6 条否决保持不做。

## 3. 检查与构建

| 检查 | 结果 |
|---|---|
| 全量 JVM 单测 | **343 / 343 通过，0 失败，0 跳过**（41 个测试类） |
| 新增 JVM | `PrintSheetTest` 4 项 |
| instrumented | **`PrintPdfDeviceTest` 3/3 台模拟器通过**（API33：yanxu-audit172、yanxu-deepseek-gaps、yanxu-independent1716） |
| `:app:assembleRelease` | 通过；`lintVitalRelease` 通过 |
| 安装 | release 1.15.0 安装到 `yanxu-audit172` 并启动；`dumpsys` 显示 versionCode 34 / versionName 1.15.0 |
| 未执行 | 真实打印机/纸张输出；旧 `NavigationTest` 仍为既有失败，未重跑/未计通过；升级/重启/ZIP/TalkBack/大字号/横屏/真机/Android 16 未验证 |

## 4. 安装包

- APK：`F:\学习app\dist\YanXu.apk`，18,405,289 字节，SHA-256 `5ca3977eff8005aeaf9ee57b626b4ec0b5d0c20dfb9c28933f92598316340bc7`。
- 证书：`androiddebugkey`，SHA-256 `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`。
- `dist/manifest.json` 的 `sourceCommit`：`86cd01241400b023562cdc4e85defa00b693731d`；APK 不入 Git。

## 5. 真实剩余

13 条未实现：`C04 C10 C11 C16 C27 C31 C32 C34 C35 C37 C50 C56 C62`；7 条部分实现：`F09 C06 C14 C21 C25 C42 C46`。下一批优先 C37 整卷、C10 隐私遮挡、C11 起点校准、C16 整块保护，再补 C27 C++ 追踪、C31 图解、C32 英语证据、C35 高数图。

## 6. Git

- 分支 `main`；本批代码提交 `86cd01241400b023562cdc4e85defa00b693731d`。
- 文档/发行提交与远端核对见最终回复。
