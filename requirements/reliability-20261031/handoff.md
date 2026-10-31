# 2026-10-31 修复轮交接（已测试候选，未发布）

分支 `task/reliability-20261031`；产品与设备驱动来源 `459a4b96d19e9f3975633b4e5ebd501dfa7bf890`；开工基线 `4487046`。串行、无子 Agent、无项目副本或 worktree。开工暂存为空，无相关已有修改，不制造空 checkpoint。既有及未归属修改/未跟踪项未暂存、未清理；本线按明确路径提交。

## 交付身份

- **Git 备份快照**：f00110b、47e9797、af8503e、0c073c1、459a4b9 分批推送并核 SHA；最终文档提交与远端 SHA 见 `build/reliability-20261031/git-final-identity.json` 和最终回复。
- **已测试交付**：2.0.32 / 75 候选，`app/build/outputs/apk/release/app-release.apk`，20,794,046 字节，SHA-256 `f8e2d60f26615fcc2b51f72a6f59605ea38d72c53ef71a1fb82a81876858db55`。
- 包名 `cn.yanxu.study`，min26 / target36，非 debuggable，v2/v3 签名有效；原证书 SHA-256 `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9` 未换。release 产品输入 **219/219**、实际 APK 资产 **9/9** 与来源现文一致，遗漏 0。两台模拟器实际安装目标包及测试包摘要均核对。
- 设备测试 APK SHA-256 `80adc1374d9b98756e27c5d9eecd841a5f5ecfec455577fda8d07612f9a4b4fa`；JVM/debug lint 与 release 设备结果分别记录。
- **已发布**：本轮没有发布、没有合并 main、没有 Tag/Release。`dist/YanXu.apk` 仍为正式 2.0.31/74，SHA-256 `bf11e8fc8298565489c3787f62b3b15bb81ca807ce73258c2650820d3f89c8b3`，未覆盖。Git 备份不替代设备学习数据备份。

## 完成内容

共享 JSON 32MiB、附件 200MiB、解压总量 512MiB 的规则，附件和 SHA-256 流式读写；保留完整附件、校验清单、引用检查、只读预览、安全副本、事务及偏好回滚。取消清理暂存。私有安全副本允许如实保存未完成引导/空目标状态，外部空包仍拒绝；时钟回拨不淘汰当前副本，保留导出用 UUID 避免同一时间戳覆盖。

保存主动刷新与 Room 失效共用 25ms 队列；读中再写进入下一轮，保存回调等待对应状态。未整体重写 ViewModel。AI 聊天页按实际可用高度压缩固定区，修复 API36 横屏 IME 挤小输入框；图片授权和费用确认保留。

新增一份词根定义入门五题卷；修订当前范围数学端点题和 408 兼容接口题各一题，assessmentId 升 v2，保留历史成绩快照。CI 增加 JVM 测试和 lint，资产改动纳入 JVM 输入指纹。架构、联网/密钥、备份和版本文档同步。

## 最终候选实测

| 检查 | 已读 / 期望 / 遗漏 | 通过 / 失败 / 跳过 |
|---|---|---|
| JVM 用例（106/106 编译类有 XML） | 804 / 804 / 0 | 804 / 0 / 0 |
| API33 release（含升级及进程读回） | 70 / 70 / 0 | 70 / 0 / 0 |
| API36 release | 28 / 28 / 0 | 28 / 0 / 0 |
| 原生 IME 控件矩形（每 API 四布局、三个控件） | 24 / 24 / 0 | 24 / 0 / 0 |
| 截图文件及方向尺寸，联系表复核 | 41 / 41 / 0 | 41 / 0 / 0 |
| API33 TalkBack 绑定/恢复设置 | 2 / 2 / 0 | 2 / 0 / 0 |
| 三卷结构及源码/资产一致性 | 15 / 15 / 0 | 15 / 0 / 0 |

lintDebug 成功：0 错误、50 警告、2 提示。上表通过表示对应测试或边界检查通过，不代表全部课程内容、真实档案或完整读屏验收。

API33 `yanxu-reliability-20261031-api33`（console5790/adb5791）、API36 `yanxu-reliability-20261031-api36`（5792/5793），x86_64、2 CPU / 2048MiB、SwiftShader，覆盖尺寸 480×900/160dpi 与实际 900×480 横屏。最终使用独立 ADB 5038，未重启共享 5037。全部测试数据为固定合成档案，Wi-Fi/移动数据关闭；AI 使用合成图、可控假传输，无真实 Key 读取及付费调用。正常/1.3/2.0 字号、横竖屏、真实 IME、确认/撤回和备份取消已覆盖；备份另测 1.6 字号。TalkBack 仅核对实际服务绑定及恢复设置，**完整朗读交互未验**。

## 容量与反例

两个 API 各实跑五份合法单页合成 PDF：32MiB−1、32MiB、32MiB+1、200MiB−1、200MiB。大体积来自有效 PDF 内的填充流；每份用 PdfRenderer 实开并渲染，完整走导入→导出→预览→恢复及安全副本预览，逐份 SHA-256、页数、引用和学习身份 9/9 一致，预览不改库。夹具串行生成与清理。

200MiB+1 实际导入拒绝；两个 API 各 7 类坏包/超限反例：损坏 ZIP、摘要错误、缺附件、非法路径、JSON 32MiB+1、附件 200MiB+1、总量 512MiB+1，均核对预期原因和原库不变。另有导入/导出/预览/恢复四阶段取消、事务及偏好回滚、空目标安全副本。32/200/512MiB 整值与相邻字节还做 JVM 逻辑边界；**512MiB 整值成功全档往返未做**，不与实际 PDF 五个正例混称。最多 19999 附件、20002 ZIP 条目，PDF 100 份/每份 3000 页，均保留限制。

## 七天小测

范围固定 2026-10-31 至 2026-11-06；前后 **42 个任务 ID 集合不变**，JVM 投影与两个 API Room 实际计划集合相同。不含内部未排内容，不代表真实用户档案覆盖率。初筛 35 有效/7 缺卷，新增后 **36 有效/6 缺卷**；每有效任务唯一一份五题，逐卷作答后复绑，成绩不变。

`english-129#0` 仅要求读定义，可依据 British Council 可靠知识来源命题，新增 5 题并本地审核；不冒充黄皮书原题或核实教材版本。剩余 `english-129#0#1` 至 `#0#6` 缺实际习题/词表，范围未确认，明确缺卷。来源、无页码声明与审核在对应 drafts 三件套。

三卷 15 题完成结构、选项和资产逐字段一致性复算；新增 5 题、修订 2 题人工核对，无第三方学科审定。全库内容审计读取 514 卷/2570 题，**仍退出 1，有 2 对范围外既有重复题干**；增量审计确认未动且不在固定 42 内，不能写成全库内容审核通过。

## 性能原始口径与结果

release、同一 AVD 配置、相同 JSON 字节和 SHA、相同操作顺序。每档 3 预热+10 正式。保存计时为 actResult 发出至状态已发布后的主线程回调；700ms 失效观察窗另算；standalone snapshot 含 Room 排队、全表读取与对象构建。30 秒周期刷新保留。原始每个样本及读取次数在 validation.json 和设备 JSON。

| 档案 | 保存中位数 ms（前→最终） | 独立 snapshot 中位数 ms（前→最终） | 正式观察窗整库读取总数 |
|---|---|---|---|
| 20 条辅助记录 | 30.709 → 35.672 | 21.142 → 6.574 | 20 → 10 |
| 3000 条辅助记录 | 306.847 → 106.002 | 334.298 → 81.465 | 21 → 10 |

小档最终保存略慢；最终长档样本更快，但中间 V5 同协议保存中位数为 40.254/578.427ms，长档曾明显回退，原始系列仍保留。**证明了固定负载下重复读取减少，尚未证明稳定的端到端提速**。宿主未完全隔离，snapshot 时长含排队，未做 CPU/I/O 分解，不把全部差异归因于队列；不报 p95 或提速百分比。

## 覆盖升级与进程恢复

专用模拟器准备阶段重装合成环境后，在旧正式包上播种六类身份及 33MiB+1 PDF；升级段只有 `adb install -r`，无卸载/清库。旧 2.0.31/74→最终候选 2.0.32/75，firstInstallTime 前后均为设备记录 `2026-10-31 05:11:58`，装机摘要一致。任务、笔记草稿、书签、小测绑定、试卷草稿、成绩及缺草稿反例 7/7；附件资料身份、字节数、SHA、1 页 4/4。

随后真实进程 PID 6811→force-stop 后确认无进程→新 PID 6880。再启动独立 instrumentation 进程重复逐身份读回 7/7 和附件 4/4；不以 Activity 重建冒充进程终止恢复。旧包播种 2/2 用例另列，不算最终包 98 例。

## 命令与证据

```powershell
.\gradlew.bat :app:assembleRelease :app:assembleReleaseAndroidTest :app:testDebugUnitTest :app:lintDebug -PyanxuTestBuildType=release --console=plain
python -X utf8 build/reliability-20261031/check_evidence.py selftest
python -X utf8 build/reliability-20261031/final_report.py --self-test
python -X utf8 build/reliability-20261031/final_report.py
```

实际设备命令及归属保护在 `build/reliability-20261031/run_final_matrix.ps1`、`run_final_upgrade.ps1`；原始日志 `final33-*.log`、`final36-*.log`，每份有 runner 结果与 logcat。`viewport-final-build.log`、正常模块 `app/build/test-results/testDebugUnitTest/` 和 `app/build/reports/lint-results-debug.*` 为本轮本地结果。CI 使用 `bash ./gradlew :app:testDebugUnitTest :app:lintDebug --no-daemon`，只上传报告，不依赖私人数据、签名密钥或 API Key；远端运行未观测，不能宣称 CI 已通过。

- `final33/`、`final36/`：PDF、绑定及逐样本 JSON；baseline 在 `device33/perf-before-*-results.json`，baseline 包摘要在 baseline-apk.txt；V5 原始样本在 `v5-final33/`。产品/测试包摘要在 final-provenance、final-signature、*-installed-sha 文件。
- `final33-ui/`、`final36-ui/` 及联系表：23/23、18/18 张；原生 IME 日志由外部脚本检查 24 个矩形；测试中截图后还做草稿落库/重开身份检查。
- checker 正反自测 4/4；最终报告计数/细线反例自测 4/4；矩阵归属和 UID 解析自测 6/6；升级归属自测 2/2；增量题审计正反 2/2。PDF 生成器每设备五次有效/损坏控制，各次 2/2。均有预期与实际，不接受缺结果或用别的异常顶替目标原因。
- Git 门禁为 diff --check、hygiene、git_backup_check 及 cached check/list；原始记录在 final-gates.log，推送核验在 git-final-identity.json。只上传本线明确源码/文档/精简合成结论，原始 APK、夹具、缓存、助手状态和私人数据不上传。

## 失败过程与边界

初次 instrumentation 的 BuildConfig 引用已改为实装 flags；V1 空目标安全副本拒绝、V2 时钟回拨淘汰新副本均已实测修复。旧备份测试按最大 mtime 取错安全档，改为本次新增唯一身份，未放宽内容断言。API36 ZIP 路径先被系统拦截，测试只接受该确切平台原因或应用原因。

文档收尾改写版本标记曾被 hygiene 拒绝，已按原门禁恢复明确的“未发布源码”标记，未修改或绕过检查器；失败日志保留 final-gates-readme-marker-failure.log。

共享 ADB 5037 无响应后改独立 5038；一次 shell 创建外部报告目录导致应用 EACCES，修正本轮目录归属后重跑，未扩大应用权限。中间候选小测 UI 首次无 Compose 根，最终矩阵显式唤醒/解锁并终止前次进程后完成，原断言保留。API36 UID 字段 appId 与旧 userId 不同导致工具拒绝，加入正反解析控制后重跑。

V5 虽有旧测试通过结果，截图发现横屏 IME 遮挡；加强后旧包反例实跑失败，记录在 ime-probe36.log。最终布局修复后重建 f8e2d60…，两个 API 全部关键用例重跑，并复核最终 41 张截图。旧报告与失败保留 V5 身份，不能并入最终通过数。

未验：真机、厂商后台策略、真实模型/识别准确率、真实用户档案覆盖率、长期观察、完整 TalkBack 朗读交互、远端 CI 结果。无真机和真实模型费用授权不阻断本轮模拟器交付。

## 在飞与接手

无在飞 Agent、构建或设备测试；本轮两个 AVD 已关闭，专用 ADB 已关闭，共享服务未处理。临时原始证据保留在 build，本线无需继续后台作业。接手第一步：复算 final_report.py，核对候选 APK 摘要与任务分支远端 SHA；新的真机/真实服务验证须按后续实际授权另行执行。本轮未发布身份保持不变。
