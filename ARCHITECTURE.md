# 架构与数据库

单个Android应用模块：`ui`（Compose和ViewModel）→`data.Repository`（事务、附件、任务操作）→`Room`。`engine.Planner`是可单测的确定性纯Kotlin逻辑。课程资源置于assets，界面不硬编码每日任务。Settings通过DataStore存储主题和通知选项。

## 数据关系

| 表 | 主键与关系 | 用途 |
|---|---|---|
| UserProfile | 单例id | 开始日期、预算、学期开始、政治开始、复习间隔 |
| ExamGoal | 单例id | 院校、专业、日期、分数和科目 |
| Subject | id | 数学、408、C++、英语、政治 |
| SyllabusNode | id → Subject | 概念、练习、材料、前置ID、参考年份 |
| LearningTask | id → SyllabusNode | 日期、微任务状态、步骤、难度和备注 |
| TaskAssignment | id，taskId唯一 → LearningTask | 当地日期与当天分钟区间 |
| LearningSession | id → LearningTask | 实际有效时长，与任务完成状态分离 |
| EvidenceImage | id → LearningTask | 私有附件文件名、说明、订正、错误标记 |
| PracticeAttempt | id → task/node | 每次正确率、独立程度和题型 |
| WrongQuestion | id → task/evidence | 错因、思路、重做日期和独立重做状态 |
| ReviewSchedule | nodeId → SyllabusNode | 下次复习日期与间隔阶段 |
| MasteryRecord | nodeId → SyllabusNode | 掌握状态、依据与分题型记录 |
| CourseSchedule | id | 单双周、周次、日期例外和占用时间 |
| StudyAvailability | id | 每周学习窗口与休息日 |
| DailyReflection | 当地日期 | 理解、困难、调整和精力 |
| MockExam | id | 来源年份、分数、限时、独立程度、考试类别 |
| StudyPlanVersion | id | 规则版本与计划导入撤销快照 |

外键在数据库开启；日期、节点和任务引用建立索引。任务`date/nodeId/kind`组合唯一。数据库upsert使用Room的更新语义，避免REPLACE删除父记录导致级联丢失。前置知识图由应用层检查引用与环。

数据库版本1已通过KSP输出结构至`app/schemas`。后续版本须提供明确Migration及迁移测试，禁止destructiveMigration；当前应用不以删除数据库作为升级策略。

## 附件与生命周期

附件写入应用files/evidence，先完成复制、压缩和方向修正再写入数据库；失败时删除新文件。相册使用Photo Picker，相机使用FileProvider及系统拍照应用；无需完整相册权限或相机权限。文件每次采用UUID命名。删除单份附件前检查是否仍有引用。代码文件按文本查看，不执行代码。

计时使用单调时钟，每5秒落盘，应用进入后台暂停。进程意外结束最多丢失未保存的约5秒，已保存部分不丢失。时长不决定掌握度。

## 备份与计划

ZIP 包含 data.json、preferences.json、checksums.json 以及 evidence/、pdf-materials/、chat-files/ 的全部被引用附件。导出完成后走同一只读恢复预览自检，再发布到目标地址；不会通过漏附件制造成功。预览在独立暂存目录检查版本、路径、重复条目、数量、未压缩体积、流式 SHA-256 和引用，不改数据库。确认后先生成并校验恢复前安全副本，以新 UUID 复制附件，再在 Room 事务内替换关系数据；失败回滚关系数据、偏好和新文件，取消释放本轮暂存。提交开始前检查取消；提交及提交标记在不可取消区内完成，避免已提交的数据指向被回滚清理的文件。

以下容量与生命周期描述对应本轮补修（协议见[备份读写协议](requirements/parallel-core-20261031/backup-protocol.md)）。恢复前安全副本放在应用私有目录，通过「我的」提供最近 3 份恢复入口；完整外部备份应由用户用系统文件选择器导出。PreferenceBackup 校验并恢复主题、通知等设置及文案历史，保留兼容基本类型，再重建后台调度；API Key 位于独立安全存储，不在其中。

BackupLimits 区分 JSON 元数据单项 32MiB 与 PDF/图片/会话附件单项 200MiB；**外部 ZIP** 的解压总量（含清单）512MiB，最多 19999 附件、20002 ZIP 条目；PDF 最多 100 份、每份 3000 页。容量依据未压缩字节，压缩率不扩大上限，摘要逐块读取。

**内部恢复前安全副本**用另一套有限策略，因为导入允许形成超过 512MiB 的合法档案（PDF 100 份 × 每份 200MiB）。其总量上限为 `100 × 200MiB + 4 × 32MiB`，可由 `PdfLimits.MAX_MATERIALS`、`MAX_ATTACHMENT_BYTES`、`MAX_METADATA_BYTES` 直接复算；单项、条目数、路径与引用校验与外部侧一致，不放宽。写副本之前先按附件实际长度预检目标目录可用空间：空间不足时在替换当前档案之前明确失败，说明需要多少、可用多少，并保留原数据。**内部容量例外按包内应用自己写的标记条目 `safety-internal.json` 判定，不凭文件名**；外部 ZIP 即使改名成 `before-restore-*.zip` 并放进私有目录，仍按 512MiB 外部上限拒绝。

安全副本先写 `before-restore-*.zip.part`，写完并自检通过后才改名成正式 `.zip`：未完成产物带 `.part` 后缀，不是可恢复副本，不出现在恢复入口里，下一次恢复前会被清理。文件名含单调序号与 UUID，同毫秒不会互相覆盖；留存挑选按副本自己的序号，不看文件时间，时钟回拨不会挤掉本轮有效副本。

留存约定为最多 3 份有效副本：**已提交**保留本轮并把更早的收敛到上限；**提交前失败或取消同样保留本轮已校验完整的副本**——它是"恢复前原档案"的完整快照，失败不等于原档案已丢，失败路径只回收本轮新附件与预览暂存，未完成的 `.part` 立即删除。连续失败或取消后副本数量当场收敛到上限，不依赖未来某次成功恢复。收敛只针对本应用当前命名（带序号）的副本，升级前旧格式副本不由应用自动删除。**数据库或偏好回滚失败时，本轮副本是唯一的恢复依据，必须保留**，并在错误信息里指明它的文件名。

PDF 描述在备份边界严格解析：没有 PDF 记录与合法空数组都是合法的"没有 PDF"；坏 JSON、`null`、非数组、数组含 null 明确拒绝，不静默变成空引用集合，也不原样保留坏记录后继续恢复并删除 PDF 原件。通用 `record()` 的容错语义不因这一处改变。

当前附件本来已缺损时，安全副本带显式缺损标记和摘要；普通完整导出仍拒绝丢失附件。恢复成功后清理未引用旧文件，安全 ZIP 中保留恢复前可读取的附件字节。

私有目录内的 `before-restore-*.zip` 还允许如实保存未建库或未完成引导的恢复前状态。**存在 `checksums.json` 的副本逐项验证 SHA-256**；**没有校验清单的旧内部副本只按容量、结构和引用校验，不声称完成过摘要验证**。外部 ZIP 不因内容为空而得到内部例外。恢复该内部安全副本会回到未完成引导的状态，不能把默认库或空库伪装成已有学习档案。

计划导入仅覆盖未来无学习痕迹任务，schema 与业务规则双重验证。已开始学习的导入任务阻止撤销覆盖。

## 刷新与输入区

StudyViewModel 的保存刷新与 Room 失效通知共用 25ms 合并队列；读取中到来的请求进入下一轮，显式保存回调等待对应状态发布。30 秒周期刷新保留。减少重复整库读取的证据与保存耗时分别记录，本轮不承诺普遍响应提速。

AI 聊天页按避让系统区域后的实际可用高度收起固定栏，优先保留输入、发送和附件入口；极矮视口收起标题/上下文/附件概览，隐藏键盘后恢复。发送图片前的授权及费用确认不变。IME 验收使用原生窗口边界和完整触摸区，并复核真实截图。

## 联网与密钥

应用本地优先，无需账号。Manifest 声明 INTERNET 与 ACCESS_NETWORK_STATE。用户主动测试连接、发送 AI 对话/图片、发起 OCR/课表提取/错题分析等操作时可访问 DeepSeek；可能产生费用。选图或编辑草稿本身不代表上传授权，图片需主动发送；生成结果与修改学习数据的确认、撤回分别处理，材料中的指令不扩大权限。

AiKeyStore 使用 Android Keystore 的 AES-GCM 密钥加密本机 ai-local-secrets 中的凭据，凭据不进入学习 ZIP、Git 或故障报告。Android 自动备份关闭，卸载/换机前需主动导出学习备份；学习 ZIP 不恢复 API Key。合成图和假传输仅验证协议、交互、错误和权限边界，不证明真实识别准确率。本轮真实模型、真机和厂商后台策略未验。

Android构建配置参考[官方AGP说明](https://developer.android.com/build/releases/agp-8-10-0-release-notes)与[Compose编译器迁移说明](https://kotlinlang.org/docs/compose-compiler-migration-guide.html)。考试信息核对入口为[研招网](https://yz.chsi.com.cn/)；内置结构不宣称已获得2028官方大纲认证。
