# 2.0.5：修复 2.0.4 深测七类缺口，交付可核验的修复包

日期：2026-10-20。基线：2.0.4 / code47（深测提交 `bbe84b4f21bef1ba695f33bdb3895913186e03ed`）。交付：**2.0.5 / versionCode 48**。

本轮目标依次修复 D01–D07 并做页面精简；先复现失败，再修复，保留全部业务断言。**没有完成的真实 AI、真机、TalkBack 等验收如实保留，不宣称“64/64 完全交付”。**

## 一、D01–D07 修复结果

| 问题 | 最终行为 | 验证（全部针对最终 release 包） |
|---|---|---|
| D01 大聊天记录拖垮全库快照 | 会话行只存草稿/附件/上下文元数据，每条消息单独一行（`chat-msg:<会话>:<消息>`，含 seq 保序）；写入前按真实序列化字节校验（单行上限 512KB），超限在写入前拒绝并保留原数据。启动时对旧版超大单行（>30 万字符）先用 SQL 分片流式读出再拆分迁移，不清库、不卸载、幂等；备份/恢复（含附件重命名）与进度导出同步适配新行格式。 | `Deep204CapacityTest`：140×6000 汉字（低于公开上限）保存→`snapshot()`→完整读回，通过。新增 `ChatSplitMigrationTest`：按旧格式植入超大会话行→升级拆分→140 条完整读回、草稿保留、重复迁移幂等，通过。 |
| D02 回复覆盖较新草稿 | 所有会话落盘经会话级互斥锁串行化；回复完成只合并它自己的那条助手消息，草稿/附件/上下文以内存中较新的用户编辑为准，不再整份旧会话盖回。 | `Deep204ChatTest` 5/5：成功回复、失败回复保留较新草稿；快速双击单请求；停止保留草稿；删除会话不复活。`Regression204BoundaryTest` 11/11。 |
| D03 点任务标题不计时 | 统一学习入口 `enterTaskForStudy`：任务标题、继续、开始专注、小测、书架/错题来源跳转、桌面卡片进入**今天可执行**任务即开始或接续计时；历史/未来/已完成/已延期只查看。单计时会话，重复进入不清零、切任务先保存前一个。 | `Deep204UiTest#normalTaskTitleEntryStartsTimer`：点标题后 `timerTask==id`，通过（证据 JSON 同时显示管控联动生效）。 |
| D04 开始专注不开管控 | 学习入口在无障碍已授权时联动开启一小时管控（带 fromStudy 标记）；未授权保持真实状态并在任务页提供系统设置入口，不假装已锁机。学习计时暂停时结束联动管控，不留无人管理的一小时；手动从管控页开启的不受影响。放行应用、三次退出等约定未改动。 | `Deep204UiTest#startFocusButtonAlsoStartsEnabledGuard`：计时中且 `guardRemaining>0`，通过。`PhoneGuardDeviceTest`：真实启动未放行 Chrome 被拦截、三次退出流程，通过。 |
| D05 未选答案用工具漏记辅助 | 打开作答即登记小测会话身份（`quiz-session:<任务>`，含卷印章），与是否已选答案无关；提交后清除，新一轮重新登记，不继承上一轮标记。 | `Deep204UiTest#toolBeforeFirstAnswerIsStillAssistedEvidence`：打开→不选→关闭→计算器→返回作答→提交，independence≠0，通过。 |
| D06 过期草稿挡住当前卷 | 辅助证据候选按新到旧逐个校验卷身份（草稿活跃、5 题、卷未过期、与当前卷同序），过期候选跳过继续找，不再先选无效项提前返回；显式指定任务时只看该任务。 | `Deep204QuizTest` 3/3：过期草稿不挡当前卷、公式速查只标记显式任务、非法独立程度被拒绝。 |
| D07 非法枚举被辅助降级洗白 | 任何 `maxOf`/降级之前先 `require(independence in 0..3)`；拒绝时不插入尝试、不清草稿、不改掌握度。 | `Deep204QuizTest#invalidIndependenceIsNotConvertedToAValidResultByAssistance`：-1 被拒绝，通过。 |

## 二、页面精简

- 任务页技术说明（单调时钟、进程被杀、每 5 秒保存）移入「计时与恢复说明」「计时说明」展开区；首屏为紧凑计时状态条＋书目章节＋本步动作。
- 撤掉全局底部悬浮「计时进行中」条：它与首页快捷入口重叠、并与任务页/焦点卡/通知栏的暂停操作重复；全局暂停走计时通知的操作按钮。该悬浮条此前会遮挡快捷芯片导致误触。
- 任务页底部保留单一主操作（计时中＝暂停专注）；`FocusStatusBar` 的切换任务操作降为文本按钮。
- 鼓励文案在任务页与测验结果页可点击换句（今日页原有能力保留）。
- AI 设置与聊天页维持 2.0.4 已精简的层级，本轮未再改动。
- 附图：`evidence/delivery-2.0.5/ui205-home.png`（快捷栏无遮挡）、`ui205-task.png`（进入即计时、管控真实状态、说明折叠、鼓励可换句）。

## 三、实际验证

### 最终源码
- `:app:testDebugUnitTest`：**445/445，0 失败、0 跳过（63 类）**。
- `:app:assembleRelease`、`lintVitalRelease`：通过。

### 针对 2.0.5 release 包（安装后拉回 base.apk 哈希一致）
| 套件 | 结果 |
|---|---|
| Deep204ChatTest | 5/5 |
| Deep204QuizTest | 3/3 |
| Deep204UiTest（D03/D04/D05 真实页面） | 4/4 |
| Deep204CapacityTest | 1/1 |
| ChatSplitMigrationTest（新增迁移回归） | 1/1 |
| Deep204MaterialRouteTest（资料入口全链路） | 1/1 |
| Regression204BoundaryTest | 11/11 |
| Regression204QuizEvidenceTest | 4/4 |
| Regression204UiTest | 4/4 |
| **合计** | **34/34，0 失败** |

运行器：[tools/verify_205_release.py](../tools/verify_205_release.py)；机器摘要与逐套原始输出：[evidence/delivery-2.0.5/](evidence/delivery-2.0.5/summary.json)。

### 更广的设备回归（同一构建、debug 目标）
Acceptance1717UiTest 18、Acceptance1717ContractTest 17、Acceptance202DeviceTest 7、Acceptance202CoreTest 3、Remediation203DeviceTest 9、Remediation203UiTest 2、RecoveryDeviceTest 2、AppReliability1715DeviceTest 5、SecondRemediationDeviceTest 19、PrintPdfDeviceTest 1、PaperExamDeviceTest 1、StudyFlowDeviceTest 2、TaskQuizDeviceTest 1、NavigationTest 1、PhoneGuardDeviceTest 1、BookEntryDeviceTest 2、Horizon178DeviceTest 1、ScheduleDeviceTest 1 —— **全部通过**。`Deep1711RepositoryTest` 保留 2.0.4 审计已定性的 3 项旧夹具/旧策略失败（测试维护债，非本版回归）。

### 测试维护修正（保留原失败结果与原因，不放宽业务断言）
- `Deep204MaterialRouteTest` / `ScheduleDeviceTest`：审计基线失败原因已定性——① 前轮遗留计时会话使首页标题变为「正在计时的就是这一件」（本轮 D03 后为合法状态）；② 滚动后按钮停在视口下缘之外，语义/触摸点击均落空。修正为：夹具先停计时服务并清偏好；点击改为「小步上滚＋真实触摸」循环直至资料对话框出现。原有材料、作答、课表断言全部保留，现全链路通过（滚动、Dialog、原文、作答记录证据在 evidence 目录）。
- `NavigationTest` / `Horizon178DeviceTest` / `TaskQuizDeviceTest` / `StudyFlowDeviceTest`：按 D03 新行为同步——任务页自动计时后按钮为「暂停专注」、任务状态为「学习中」、首页标题可为「正在计时的就是这一件」；计时已激活的断言全部保留。
- `TaskQuizDeviceTest`：恢复审计曾做过的「按当前卷第 5 题真实答案核对」，去掉硬编码「正确答案：A」。
- `Acceptance202DeviceTest/CoreTest`：仓库副本同步审计快照的专用 AVD 标签。
- 测试环境：一次 Chrome 首流向导遮挡曾使测试偶发超时，已在专用 AVD 上完成首流后消除（环境问题，非产品问题）。

## 四、需求状态矩阵（实现状态＋验收状态）

口径说明：「验收·本轮」指本版针对 2.0.5 的证据；「验收·沿用」指 2.0.4 审计通过的定向路径且本轮未改动该路径（旧通过不自动升级为完整验收）。F02 映射校正：**F02＝任务耗时校准**（`TimeCalibration`；历史 delivery-2.0.0-final.md 把 F02 写成纸书回访是错的，纸书回访是 F04）。

| 编号 | 实现 | 验收状态 |
|---|---|---|
| F01 拍照错题 AI/分类/复习 | 已接入 | 部分：本地拍题、分类、筛选、随机复习、已会排除、错题回归通过；**真实 Key 的识题/指错/归纳链路未验收** |
| F02 任务耗时校准 | 已接入 | 沿用（本轮未改动；无新证据） |
| F03 每日完成线 | 已接入 | 沿用（今日页完成线回归通过） |
| F04 纸书错题回访 | 已接入 | 沿用（PaperExam/BookEntry 回归通过） |
| F05 蒙对标记 | 已接入 | 沿用＋本轮（QUIZ06 相关探针在小测套件内通过） |
| F06 难度反馈 | 已接入 | 沿用（DifficultyFeedbackPanel 未改动） |
| F07 学习记录搜索 | 已接入 | 沿用（StudyHub 搜索路径未改动） |
| F08 课表 AI 分析排程 | 已接入 | 部分：本地导入/校正/排程/撤回回归通过；**真实 AI 课表识别未验收** |
| F09 进入任务自动计时与管控 | 已接入 | **本版重点修复并通过**：标题/继续/开始专注/桌面卡片进入即计时；已授权管控联动（真实拦截 Chrome＋三次退出）；未授权如实显示。任务切换/重入/暂停规则见统一入口实现 |
| C01–C07、C09–C18 | 已接入 | 沿用（相关页面未改动；本轮回归覆盖 C01/C03/C06/C07/C09/C11/C14/C16/C17/C18 所在路径） |
| C19–C25 | 已接入 | 沿用（错题对照/回基础材料/打印/生词本/篮子/讲题回归通过） |
| C27–C29、C31–C37 | 已接入 | 沿用（C++ 追踪、课表提醒、桌面卡片入口本轮并入 F09 统一入口并通过；过程图/目录/高数图/整卷/打印路径未改动） |
| C38–C43、C45–C47、C49–C51、C53、C56–C62 | 已接入 | 沿用（C61 工具辅助为本轮 D05/D06 重点，通过） |
| C26/C30/C48/C52/C54/C55 | 否决项 | 继续排除，未恢复 |

**不能宣称 64/64 完全交付。** 未验收项见下节。

## 五、本轮未验收（如实保留）

1. **真实 AI**：有效 Key 的认证/生成、图片理解、OCR、课表识别、分题、目录、讲题、追问端到端——未执行（无授权调用，0 次付费请求）。传输替身只证明请求组装、并发与凭据逻辑。
2. **环境**：OPPO 真机、Android 16、TalkBack、实际桌面小组件放置——未执行。
3. **升级**：2.0.3→2.0.5 的真机分阶段覆盖升级（含真实重启）未重跑；新 `ChatSplitMigrationTest` 在设备上直接验证了旧超大行的拆分迁移，但不等于全版本链升级通过。
4. **性能基准**（p50/p95 采样）、完整 ZIP 往返全集、隐私/联网边界全集：未执行。
5. `Deep1711RepositoryTest` 3 项失败维持审计定性：旧课节标识/简化材料与旧草稿接受策略的测试维护债。

## 六、安装包与 Git

- APK：`dist/YanXu.apk`（别名 `dist/YanXu-debug.apk` 同文件）。
- 大小：**18,853,997 字节**；SHA-256：`53a43b0e5f1fe6b9c83a3f4185ca30966e24b8bed62f35ec7aa8c16a8b54390f`。
- 包名 `cn.yanxu.study`，versionCode **48**，versionName **2.0.5**（aapt 实测）；签名证书 SHA-256 `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`，与 2.0.4 相同，v2/v3 验签通过；安装后 base.apk 哈希与发行包一致。
- 源码提交与推送结果在交付时核对（见任务交付说明）；版本按 [VERSIONING.md](../VERSIONING.md) 仅递增第三位，沿用签名、包名与用户数据。
- 设备为自有合成测试 AVD **yanxu-independent203-review / emulator-5566（Android 13/API33）**；所有数据为合成，0 次付费 AI 调用，无私人数据入库。

## 七、页面截图

![2.0.5 首页：悬浮条已移除，快捷栏无遮挡](evidence/delivery-2.0.5/ui205-home.png)

![2.0.5 任务页：进入即计时、管控真实状态、技术说明折叠](evidence/delivery-2.0.5/ui205-task.png)
