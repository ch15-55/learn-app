# 1.7.0 合并修复记录

处理范围：第二轮N01–N15、跨启动计时R01，以及`deepseek.md`的23条意见。保留用户要求的小任务起步、缓慢加量、课表优先、每任务5题与点击去重文案。DeepSeek基于1.5.0的历史复现、源码误读和与用户要求冲突的建议分别说明，不为凑“全修”改坏原需求。

## 第二轮问题

| 编号 | 最终处理 | 验证 |
|---|---|---|
| N01 | 预览不计债务；旧数据只使用包括已完成任务在内的真实最早日期兜底。 | completedConfirmedDayNeverTurnsForecastsIntoDebt、legacyCompletedFirstDayAlsoDoesNotCreateForecastDebt |
| N02 | 延期原任务补附件保持“已延期”，不再激活。 | attachingToDeferredOriginalDoesNotResurrectIt |
| N03 | 积压按精确剩余量扣减；不足完整学习块时保留原值。短尾数的15分钟时段明确包含收尾/机动，与积压内容量分开记录。 | sevenMinuteDebtWaitsForACompleteQuizBlockWithoutInflation |
| N04 | 未成功发送允许重试，包括已经延期但首次通知被拒的记录。 | failedNotificationRetriesAfterPermissionAndDoesNotRepeatSuccess |
| N05 | 通知按任务去重，通知模式与顺延模式共用成功记录。 | changingRolloverModeDoesNotSendSameDebtTwice |
| N06 | 完成时确认实际最后题号及阅读位置，下一题跟随实际结果；不按计划题数猜进度。 | realBookCompletionRequiresAndUsesActualLastExercise、NavigationTest |
| N07 | 不可执行的到期复习先回补可执行前置，保留原复习队列。 | blockedDueReviewSchedulesItsExecutablePrerequisite |
| N08 | 公共英语文章游标按最新保存时间生效，不被旧词汇节点盖住。 | newestReadingCursorFeedsExistingVocabularyNode |
| N09 | 首段续学保留步骤、草稿、原题与原选项，未开计时也使用已勾步骤估算剩余；后段等待当前续学结束。 | partialChecklistAndFirstOptionDraftContinueTogether、laterPartsWaitForTheCurrentContinuationToFinish |
| N10 | 未来任务顺延到原日期之后，按钮明确显示目标日期。 | deferringNextWeekDoesNotBringItForward |
| N11 | 恢复前逐键核验设置类型、时刻范围和主题枚举；无效备份不写入。 | preferencesRejectWrongTypesBeforeMutatingAnything |
| N12 | 首页直接读取未分配积压，列出分钟、来源、可安排起始日，能打开原任务。 | remainingBacklogCanBeReadForHomeDisclosure |
| N13 | 新自动续学至少15分钟；普通旧任务转续学也为小测保留至少7分钟；同一未完成续学不因碎片时段被复制。 | sevenMinuteDebtWaitsForACompleteQuizBlockWithoutInflation、fragmentedAvailabilityDoesNotCloneAnUnfinishedContinuation |
| N14 | 阅读使用自编短文检测定位、细节、推断、作者态度及语境搭配；明确标注非黄皮书原题。实际词汇仍可从所读文章录入并测验。 | originalReadingTestsCoverEvidenceInferenceAndAttitude、englishQuizUsesTheActualBookWords |
| N15 | C++14个节点分别提供对应程序、预期输出和边界说明，函数/指针/引用/递归/STL不再共用求和占位例子。 | advancedCppExamplesActuallyDemonstrateEachConcept |
| R01 | 学习计时保存并核对BOOT_COUNT；跨启动不相减，保留上次已落盘时长，清除失效运行标记。升级前无启动身份的旧计时安全停止。 | timerNeverSubtractsAcrossBootsEvenWhenNewUptimeIsLarger；RebootTimerDeviceTest两阶段实际模拟器重启 |

## DeepSeek逐条处理

| 编号 | 处理结果 |
|---|---|
| 1 | 保留用户亲自要求的25分钟轻起步；引导允许25–360分钟，首页提供直接调到120/180/240的入口。没有强迫改成大任务。 |
| 2 | 增幅允许1–10、目标到600分钟，显示达到目标约需多少达标日；修改当前时长以今天为新起点，不把旧历史增长再叠加。默认仍为2分钟，符合原要求。 |
| 3 | 30分钟起拆为至少两个完整块，高数优先；25分钟不足两个各含5题的15分钟块，因此明确只排一块，不制造超时承诺。不是“一天只准一科”。 |
| 4 | 总额度足够时每天优先高数，其他重点轮转，分配不会让首科独吞60分钟以下预算。忙课/不足30分钟时按实际约束安排。 |
| 5 | 小步模式接入科目时段锚点：数学白天、计组计网/C++下午、英语晚上；无合适时段才回退。 |
| 6 | 可在卡住的任务中暂缓3天，先学其他可执行内容；到期复习会回补薄弱前置，并提供计算/代码应用检测。 |
| 7 | 原1.5.0的“60分钟卡死”已在1.6.0修过；本次继续修剩余量守恒、尾数预算、可见积压与续学先后关系。 |
| 8 | 原1.5.0“复习按钮空成功”已有修复；本次补齐复习能生成却无法提交的前置分支。 |
| 9 | 已按用户确认的2026年12月初试适用版对接具体书名、讲次/小节；计网有出版社目录页码、原资料有59个页码定位。教材目录与官方大纲的核验不同，不把未来大纲的verified强改true。 |
| 10 | 150个易错点均改为该知识点的具体错误判断与纠正，不再复制两句通用话。升级只替换原占位内容，保留用户修改。 |
| 11 | 政治保留7个大模块用于导航，细化为46个子专题按小步轮换；未发布的当年时政不编造为已核真题。 |
| 12 | 词汇以实际文章、词表、完成小步与去重词数推进；旧文章游标不再盖住新文章。未录入词表先提供明确标注的预备小测，不再空着；不把一个节点等同5500词已覆盖。 |
| 13 | 新增150道逐点应用题，覆盖真实计算、代码追踪和案例判断；保留概念辨析作为基础检查。解析展示正确推理属于正常反馈，未因该意见删除必要答案。题库不再宣传为1500种独立题型。 |
| 14 | 概念题题干包含具体知识点；每个节点新增独立应用场景，运行时保留应用检测，数学/计组/计网的起步节点另有参数化变式。 |
| 15 | 应用题覆盖150个节点；非阅读/实际词表专项每次至少1道实际应用，不再只有4个节点能做应用检测。 |
| 16 | 导出JSON的全部题目也稳定洗牌并重映射答案；解析改用正确/错误内容，不引用洗牌前字母。评分题库必须保留答案，本地自测题库不作为保密考试系统。 |
| 17 | **源码误读，未改正确行为。** selections是位掩码，A为1，未答为0。新增“全选A保护学习痕迹”回归，确认不会被当成没做。 |
| 18 | 默认改为07:00静默日结，已有自定时间保留；通知失败可补发、跨模式不重复。狠话来自用户明确要求，没有替用户取消。 |
| 19 | 原1.5.0低分被催欠账已在1.6.0修过；保留低分完成与知识薄弱的区分并回归验证。 |
| 20 | 零记录时显示起步引导，不假称已有进步；空图表显示“暂无记录”，不再虚构“最高1分钟”。 |
| 21 | 原PDF确实内置，新增原生PdfRenderer阅读、分页及跳转，不依赖第三方阅读器、不联网；摘录与原页清楚区分。 |
| 22 | 增加本次严格模式，可整应用屏蔽QQ/微信；原用户所需的通讯放行模式保留，并说明视频号等也会被放行。仍不读取聊天或绕过系统权限。 |
| 23 | 自用Release关闭debuggable，使用原安装证书覆盖升级，工作区外保存持久密钥；首页提供备份入口和7天提示。打包工具从实际APK提取版本并生成校验，拒绝不同证书、调试APK或失败验证结果。 |

## 教材确认与来源

用户于本轮明确确认：“2026年12月考研版的，他这一版出的所有书目都购入了”。按2027考研版目录组织材料；这不自动修改用户原先的目标初试日期。

- 高数使用《基础30讲·高等数学分册》具体讲次，书名/ISBN由[新华书店](https://item.xhsd.com/items/110000104784865)确认，讲次参考[浙江新华书店书目目录](https://www.yuntaigo.com/book.action?recordid=bm1remJoZmM5Nzg3NTc2MzU4NjI5)。讲次下的知识点拆分是本App安排，不冒称书内原小节编号。
- 王道计组的版本、作者和章节依据[电子工业出版社书目](https://www.phei.com.cn/module/goods/wssd_content.jsp?bookid=69045)，小节目录交叉核对[新华书目](https://www.yuntaigo.com/book.action?recordid=bm1tYWZsb2M5Nzg3MTIxNTE3OTQ1)。未获得可核纸书页码时使用章节小节。
- 王道计网的页码和习题起始页依据[电子工业出版社2027版目录](https://www.phei.com.cn/module/goods/wssd_content.jsp?bookid=68922)。读页范围是定位范围，每次仍只读任务指定的小段，不一次吞完整页段。
- 用户提供的计网原PDF在APK内，59个资料点引用的页码范围均经PdfRenderer检查未越界；该检查不等于独立审校PDF全部数学/网络内容。

核对日期2026-10-17。纸书未提供全文，不编造张宇/黄皮书页码或具体真题答案；App题库为自编补测，不冒称出版物原题。它不能替代纸书完整练习或预测录取成绩。

## 交付与验证

最终结果见根目录`TEST_REPORT.md`和`dist/manifest.json`。本轮原始失败日志保留，最终通过日志独立记录。真实OPPO及Android16运行时仍未测试。
