# 研序版本号与提示词规则

## 当前状态：2.0.33 / versionCode 76（本地已测候选同步至 dist，未创建正式发布）

2026-11-04：根据用户“更新”指令，将全面测评补修的 **C4b 同字节生产 APK** 同步至 `dist/YanXu.apk` 及兼容别名 `dist/YanXu-debug.apk`。不重新构建、不重复升版；包名 `cn.yanxu.study`、非 debuggable，原证书 v2/v3 签名有效。

两份文件均为 **20,843,524 字节**，SHA-256 `3f7811d3a9d5818d135f3f36a323fd11529e5e8f0aa40bee98482f7b092c8b3e`。证书 SHA-256 `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`。APK 保留本地，不上传 Git；元数据与交付记录提交任务分支，不推 main、不建 Tag/Release。

该候选包含冻结的其他线未提交输入，**单独 checkout 本任务 HEAD 不能重建完整 APK**。本次再次核对 478/478 输入，遗漏 0、摘要差异 0；完整归因见 [交付记录](requirements/dist-update-20261104/delivery.json)。

原 C4b 产品证据为 50 项计划：通过 47、失败 2、执行错误 1、跳过/未执行/不适用/遗漏各 0；JVM 115 类 / 938 例，失败/错误/跳过/遗漏各 0；lint 0 错误 / 59 警告 / 2 提示。本次仅核验交付身份，未重新执行这些产品测试。失败和未验边界见 [本轮报告](requirements/ce-fix-20261103/report.md)；API33 的完整 UI、API36 的数据层验证不能扩大为真机或长期提分结论。原 2.0.31/74 本地文件与清单证据保留在 `build/dist-update-20261104/previous-local-delivery.zip`。

## 上一审计候选：2.0.33 / versionCode 76（2026-11-02 第四轮历史记录，以下结果不属于 C4b）

2026-11-02：审计修复轮。依据 `build/audit-20261102/审计问题清单.txt` 的 42 组实现问题与 8 组验证/体验缺口，
分四轮闭环：第一轮（上午）闭环 26 项并迁入 11 个审计反例；**第二轮（同日续修与补验）修完剩余 9 项未修**
（A11、A12、A14、A17、A22、A28、A31、A40、A42），**纠正 A18 的口径偏差**（考试周减量改到份额层，只减新学），
并复核 A05/A06/A08/A30/A36/A39 六项"已标完成"的残留边界；
**第三轮（尾项修复与证据收口）**把 A18 的三处真实调用链断接补上（全程/近程/实时顺延），
给 A39 补上与备份上限自洽的容量契约，修正设备证据的保存方式，重建覆盖升级的证据链，并对齐文档口径；
**第四轮（A17 闭环与重验）**把第三轮没闭环的 A17 课表提醒队列修好并在 **Android 16 模拟器上转绿**，
重跑全量 JVM、lint、候选包与两台专用模拟器的设备证据。

逐项状态见 [本轮逐项闭环](requirements/audit-fix-20261102/issues.md)与[本轮交接](requirements/audit-fix-20261102/handoff.md)。

同批只升这一次版本号（2.0.32/75 → 2.0.33/76），versionCode 连续递增、不重置；**第三、四轮续修不再次升版**。

**本轮验证边界（不扩大）**：JVM 全量 **114 类 / 924 例**，失败 0、错误 0、跳过 0、遗漏 0（按本轮 JUnit XML 复算，
其中本轮新增 A17 规则回归 4 例）。lint **0 错误 / 44 警告 / 2 提示**（与第三轮同；本轮改动文件里的 lint 条数为 0）。
**A17 已闭环**：根因是 worker 与"下一次提醒"共用同一个 unique work 身份（`ExistingWorkPolicy.REPLACE` 的官方语义会
取消并删除同名未完成的工作，**含正在执行的 worker 自己**），加上排队轮次是在**交接那一刻**读的，
而 `enqueueUniqueWork` 异步 ⇒ 重建与交接交错时旧 worker 会给一份**已被重建取消**的任务写下"已排"登记，
下一轮据此早退 ⇒ **当天的课表提醒静默丢失、队列为空**。改法：两个槽位交替（worker 与下一次提醒不共享身份）、
排队轮次在入队时写进 inputData 并在交接前核对、队列读改写串行化。
题库内容审计 514 份 / 2570 题：重复题干 0 处、长度泄答 0 处。
**同一 release 候选包**（2.0.33/76，**20,843,519 字节**，SHA-256
`3a037bca461a419fe416ab13a141d539735cd1ed12c390a9d0d2496862ffd9a0`，非 debuggable，
v2/v3 签名有效、证书与正式包同一张）在**专用模拟器**上跑设备用例：
API33（Android 13）**22/22 通过**；API36（**Android 16**）**22/22 通过**；
另有 API36 上"不清数据连跑 8 轮"的 A17 并发重建复现环 **0 失败**（改前同环 8 轮里失败 3 轮）。
覆盖升级 **2.0.31/74 → 2.0.33/76** 由外部脚本重建证据链：播种用例**跑在旧包上**（用例内自断言版本），
`install -r` 覆盖安装候选包（不卸载、不清库），firstInstallTime 不变、装机摘要等于候选包，
读回用例**跑在候选包上**，八类学习数据身份（任务、笔记草稿、小测绑定、试卷草稿、成绩、作答、错题订正、计时、附件）逐项读回并保留缺项反例；
两台各 **11/11 核对通过**。

**仍未验**：**真机与 OEM**（Android 16 **模拟器**已覆盖，未验的是真机、厂商后台策略与权限弹窗）、TalkBack、
**真实模型调用**、真实用户档案、七天观察、性能分位、全库学科审定；
**A17 跨天真实到点投递**（模拟器上验证的是"排得对不对、丢不丢"，不是系统会不会准时送达）。
**A18 仍是部分修复**（本轮没有动排程引擎；真机体感与长期观察未做）。
模拟器与合成环境的结果**不扩大为真机、真实服务或长期使用结论**。
本轮**不产出正式发布**：未改 `dist/`、未创建 Release/Tag、未推 main；正式包仍是 2.0.31/74。

> **构建工具注意（2026-11-02 实测）**：本机 Gradle 增量构建会漏改动（类文件已重编而 dex/APK 仍报 `UP-TO-DATE`，
> 产出不含最新改动的 APK）。候选包用 `--rerun-tasks` 强制重建；**交付前必须核对 APK 的 SHA-256 与构建时间**。
> 同两次重建的 APK 大小会有几百字节差异：逐条比对后确认是 **zipalign 16KB 页对齐填充**随 dex 字节偏移变化，
> 条目清单与未压缩内容一致（不是内容缺失）。

### 上一候选：2.0.32 / versionCode 75（已测快照候选，未发布）

2026-10-31：D1/D2/D3 备份补修及计时/提醒/搜索边界核查交付仅限已测提交 `2e60567c5b4990ec8d3c6c80f6aff5bf38d266a3`，见[该轮交接](requirements/parallel-core-20261031/handoff.md)与[验收数据](requirements/parallel-core-20261031/validation.json)。同批未再次升版；正式包和 dist 不变。用户明确选择“保留未归属改动，仅交付已测提交 2e60567”，当前工作树的新增备份改动未验证且不纳入交付，未据此重建包。

本次候选 20,794,039 字节，SHA-256 `e6be746b4ad2bfbae73ebbd2c257f9dd9d10581d0b2c41712dbd97c436c2389e`；包名 `cn.yanxu.study`、minSdk26、targetSdk36、非 debuggable，原证书 v2/v3 签名通过。产品输入 219/219 与已测 Git 快照核对（允许 Git 行尾转换）；这不代表当前工作树一致。全量 JVM 107/107 类、819/819 例；同一 Release APK 在本轮专用 API33 27/27、API36 19/19，失败/跳过/遗漏 0；lint 0 错误/50 警告/2 提示。API33 完成正式 2.0.31/74→候选的 install -r 覆盖升级及真实 force-stop 后读回；模拟器证明不扩大为真机或真实服务验证。

以下 f8e2d60… 为上一候选历史验收，不继承为本轮新代码证据；构建路径可能重建，使用前须核对实际包摘要。当前文档提交只包装已测源码，不能把后来未归属变更写成已测或已发布。

### 上一候选验收（本轮补修之前）

2026-10-31：大 PDF 备份、小测覆盖、CI 与刷新性能修复轮，仅构建候选和模拟器验收。同批只升一次；正式包仍为下方 2.0.31/74，`dist/` 身份未更改，不继承其历史测试。本轮记录见 [交接](requirements/reliability-20261031/handoff.md)。

最终候选来源 `459a4b96d19e9f3975633b4e5ebd501dfa7bf890`，20,794,046 字节，SHA-256 `f8e2d60f26615fcc2b51f72a6f59605ea38d72c53ef71a1fb82a81876858db55`；原签名、包名及学习数据身份保留。JVM 106/106 类、804/804 例，API33 70/70、API36 28/28，失败/跳过/遗漏 0；lint 0 错误/50 警告/2 提示。仅合成档案与专用模拟器，未发布。精确范围、性能正负系列、缺卷与未验项见[验收数据](requirements/reliability-20261031/validation.json)与交接；历史正式包数字保持历史身份。

## 上一正式包：2.0.31 / versionCode 74（历史记录，本地 dist 已更新为上方 C4b）

2026-10-27：AI 图片与操作可靠性轮（图片发送/理解、OCR、课表提取、错题图分析、AI 授权与撤回边界）完成后推出本地正式包。同批只升这一次版本号。

APK 来源 `c5f58a4c22a42a18dd47de403c54de8a4568b9f7`，20,776,274 字节，SHA-256 `bf11e8fc8298565489c3787f62b3b15bb81ca807ce73258c2650820d3f89c8b3`。`dist/YanXu.apk` 与同字节兼容别名 `dist/YanXu-debug.apk` 已更新；2.0.25 基线包保留。
包名 `cn.yanxu.study`、minSdk26、targetSdk36、非 debuggable；v2/v3 签名有效，证书 SHA-256 `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`，沿用旧签名。

本轮 JVM **102/102 类、796/796 例**，失败/错误/跳过 0（按本轮 JUnit XML 复算：102 份、796 例）；lint **0 错误、38 警告、2 提示**。同一 release APK 上 API33 合成模拟器设备套件 **2/2 份、35/35 例**（图片与授权 34、覆盖升级读回 1）。原产品输入 220/220 文件与来源提交一致。

覆盖升级：API33 合成模拟器 `yanxu-ai-release-20261027`，正式 2.0.30 → 本包；升级段不卸载、不清库，firstInstallTime 前后均为 `2026-10-27 09:40:00`。任务、笔记草稿、书签、小测绑定、试卷草稿、小测成绩 6 类加缺草稿反例逐项读回，**7/7 项检查**，装机摘要一致。发行门禁 `tools/package_validation.py --check-only` ok=true、problems=0。

真机、Android16、TalkBack、**真实模型调用**、七天观察、性能 p50/p95 及覆盖升级 A/B/C 各3次未验；模拟器结果不写成真机通过。未创建 GitHub Release 或 Tag。完整边界和失败过程见[发行交接](requirements/ai-apk-release-20261027/handoff.md)与[AI 图片轮交接](requirements/ai-image-reliability-20261027/handoff.md)。

## 2.0.30 / versionCode 73（上一正式包）

2026-10-26：按用户本轮“推出下一轮 APK”指令更新本地正式包。修复大字号窄任务卡时长被挤掉；汇总 PDF 视区/返回保存/长标题按钮、桌面卡片连续点击及异常输入修复。同批只升这一次版本。

APK 来源 `74978fecd09848373808d67968377e3014240f90`，20,759,894 字节，SHA-256 `e72eae3d696534edca37833d0f65cfae31862a078eb8aae2f5b7ffd01aa9e97d`。`dist/YanXu.apk` 与同字节兼容别名 `dist/YanXu-debug.apk` 已更新；2.0.25 基线包保留。
包名 `cn.yanxu.study`、minSdk26、targetSdk36、非 debuggable；v2/v3 签名有效，证书 SHA-256 `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`，沿用旧签名。

本轮 JVM **101/101 类、771/771 例**，失败/错误/跳过 0、编译类遗漏 0；lint **0 错误、49 警告、2 提示**。同一 release APK 上 API33 模拟器设备套件 **4/4 份、7/7 例**。原产品输入 220/220 文件与来源提交一致；设备测试后续仅修正定位/测量，采用 `ce0ff8f`，差异在清单 provenance 单列，不改产品包。

覆盖升级：API33 合成模拟器 `emulator-5784` / `yanxu-upgrade-a-20261025`，正式 2.0.29 → 本包；升级段不卸载、不清库，firstInstallTime 前后均为 `2026-10-24 16:57:21`。任务、笔记草稿、书签、小测绑定、试卷草稿、小测成绩 6 类逐项读回，含缺草稿故意反例；装机摘要一致，**9/9 项检查**。发行门禁 ok=true、problems=0。

真机、Android16、TalkBack、真实模型、七天观察、性能测量及覆盖升级 A/B/C 各3次未验；模拟器结果不写成真机通过。未创建 GitHub Release 或 Tag。完整边界和早期失败见[本轮交接](requirements/ui-release-20261026/handoff.md)。

## 2.0.29 上一正式包（已被 2.0.30 取代）

2026-10-25：**正式包 2.0.29 / versionCode 72**。完成今日、计划、任务详情三页适配，近义入口说明，底栏大字号、提示条与系统导航区避让；本批只升一次版本号。**按用户明确授权，在没有真机的条件下发布**，真机未验作为已知风险登记，不写成已验证。
APK 来源 `a7ce95f37694dc2747f4901aab1141309bcfb6a6`，20,759,894 字节，SHA-256 `0460e7bf58018a7002b09d134b5c1410a05bdff5ca92498dc6d21d25691f4bf4`；`dist/YanXu.apk` 与同字节兼容别名 `dist/YanXu-debug.apk` 已更新为本包，2.0.25 基线包保留。
包身份：package `cn.yanxu.study`、2.0.29/72、minSdk26、targetSdk36、无 debuggable；apksigner 实测 v2/v3 有效，证书 SHA-256 `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`，未更换签名密钥。
发行轮全量 JVM：**101/101 个测试类、758/758 例**，失败/错误/跳过 0，编译测试类遗漏 0；lint 0 错误、36 警告、2 提示。候选包设备证据 **6 份/6 例**；改前改后截图各 64/64，64 对同名同尺寸，2/2 合成夹具一致。
覆盖升级（API33 模拟器 emulator-5782，**不是真机**）：正式 2.0.28 → 本包，`adb install -r` 不卸载、不清库；firstInstallTime 不变，装机 base.apk 摘要与本包一致；任务、笔记草稿、书签、小测绑定、试卷草稿、小测成绩 6 类逐项一致，含 1 个故意反例；计数 **13/13、遗漏 0**。发行门禁 `tools/package_validation.py --check-only`：ok=true、problems=0。
未验：真机、Android 16、TalkBack、真实模型、七天观察、同档案性能测量、覆盖升级 A/B/C 三路径。完整边界见[交付记录](requirements/ui-adaptive-polish-20261025/delivery.md)、[真机验收记录](requirements/ui-adaptive-polish-20261025/device-acceptance.md)与[发行前验收结论](requirements/ui-adaptive-polish-20261025/release-acceptance.md)。

## 2.0.28 上一正式包（已被 2.0.29 取代）

2026-10-25：**正式包 2.0.28 / versionCode 71**。三页（今日/计划/任务详情）信息密度收尾，外加桌面卡片入口导航崩溃修复；本批只升这一次版本号。**按用户明确授权，在没有真机的条件下发布**；真机未验作为已知风险登记在发行清单与验收记录里，不写成已验证。
候选APK来源3236d0caf2af7a4260b9e79546c79c71d5412034，20,759,890字节，SHA-256 `fedec4b17a29ccb75d71924bd5819a9105d0a23bba3ec6c31e6e6706f7f5fbdb`；`dist/YanXu.apk` 与同字节兼容别名 `dist/YanXu-debug.apk` 已更新为本包，2.0.25基线包保留。
包身份（aapt2 实测）：package cn.yanxu.study、versionName 2.0.28、versionCode 71、minSdk 26、targetSdk 36、无 debuggable。签名（apksigner 实测）：v2、v3 有效，证书 SHA-256 `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`，与正式 2.0.26 逐字一致，未生成或替换签名密钥。
本轮同包：JVM全量回归101个测试类/757例，失败0、错误0、跳过0（按本轮JUnit XML复算；101个XML全部内部一致，编译产物中101个含@Test的类全部有对应XML，遗漏0）；lint0错误、36警告、2提示（基线35加1条仓库级Gradle包装器提示，本批改动文件新增0）；**候选包上的**设备用例2份/4例（改后采集+计划进入详情+导出3/3，覆盖升级读回1/1）；自然进程恢复4/4，旧PID24568→新PID24874；截图改前36/36、改后36/36，同一合成夹具、同一时钟瞬间采集。
覆盖升级（API33模拟器 emulator-5590，**不是真机**）：正式2.0.26→本包，adb install -r 不卸载、不清库、不清应用数据；firstInstallTime前后不变（2026-10-25 10:23:13），装机base.apk摘要与本包逐字一致；任务/笔记草稿/书签/小测绑定/试卷草稿/小测成绩6类逐项一致，含1个"缺一项必须被拒绝"的反例；计数13/13，遗漏0。桌面卡片冷启动入口无 Navigation graph has not been set、无 FATAL EXCEPTION。发行门禁 `tools/package_validation.py --check-only` ok=true、problems=0。
未验：真机、Android16、TalkBack、真实模型调用、七天观察、同档案性能测量、覆盖升级A/B/C三路径。完整边界见[候选交付记录](requirements/ui-density-polish-20261025/delivery.md)、[真机验收记录](requirements/ui-density-polish-20261025/device-acceptance.md)与[发行前验收结论](requirements/ui-density-polish-20261025/release-acceptance.md)。

## 更早版本

[2.0.27](requirements/history/version-history-2.0.27.md)、[2.0.26](requirements/history/version-history-2.0.26.md)、[2.0.25 与 2.0.24](requirements/history/version-history-2.0.25.md)。

2.0.23 及更早的详情已按「只保留最近三版」移入历史：
[2.0.23](requirements/history/version-history-2.0.23.md)、
[2.0.22](requirements/history/version-history-2.0.22.md)、
[2.0.21](requirements/history/version-history-2.0.21.md)、
[2.0.20](requirements/history/version-history-2.0.20.md)、
[2.0.19](requirements/history/version-history-2.0.19.md)、
[2.0.18](requirements/history/version-history-2.0.18.md)、
[2.0.17 及更早](requirements/history/version-history-through-2.0.17.md)。

## 常驻版本规则

- 当前源码身份见上方当前状态与 `app/build.gradle.kts`；正式包身份见上方正式包记录、实际APK及 `dist/manifest.json`。未发布源码可以先升版，但不继承正式包验收。
- 常规正式更新只递增第三位，2.0.9后为2.0.10；第二位仅用户明确要求才增，第一位不自行调整。versionCode高于所有已用/预留值，不重置。
- 同批提交、构建重试、补验不反复升版；纯文档、提示词、测评或未接入App的题稿不升App版本。
- 沿用包名、签名和学习数据；不因升版清库，schema与题库内容版本独立管理。
- 发布须核对源码版本、APK内版本、别名、大小、SHA-256、签名和发行清单；未重建核验APK不改发行身份，历史报告不批量替换版本。
- [更早版本详情](requirements/history/version-history-2.0.19.md)与 [2.0.17 及更早](requirements/history/version-history-through-2.0.17.md)按需读取，不作为当前默认行为说明。每次正式升版仅保留最近三版详情，较早内容移入历史。

## 提示词引用

新增或改写开发提示词须引用本文、`GIT_WORKFLOW.md`、`AGENT_EXECUTION.md`及 `AGENTS.md` 的禁止副本要求，并明确写出：普通更新只加第三位、versionCode连续递增、同批/纯文档不反复升版、保护签名/包名/数据、不伪造APK身份；修改前核对归属并checkpoint、分批提交、推送核SHA、失败如实报告；执行纪律按AGENT_EXECUTION末节列明。不要把历史版本号复制成当前版本。
