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

ZIP包含data.json、evidence附件及checksums.json。恢复先在独立暂存目录检查版本、路径、文件数、解压体积、摘要和引用；不在预览时改动数据库。确认后生成恢复前安全副本、以新UUID复制附件，再在Room事务内替换关系数据；失败回滚新文件。旧附件保留以支持安全副本恢复。

恢复前安全副本放在应用私有目录，通过「我的」提供最近3份的恢复入口；完整外部备份应由用户用系统文件选择器导出。主题和通知偏好独立保存，不随学习档案替换。备份上限512MB，单条ZIP内容32MB；大规模附件档案需要分批整理。

计划导入仅覆盖未来无学习痕迹任务，schema与业务规则双重验证。已开始学习的导入任务阻止撤销覆盖。没有账户、广告、远程服务和API密钥；Manifest不声明INTERNET。

Android构建配置参考[官方AGP说明](https://developer.android.com/build/releases/agp-8-10-0-release-notes)与[Compose编译器迁移说明](https://kotlinlang.org/docs/compose-compiler-migration-guide.html)。考试信息核对入口为[研招网](https://yz.chsi.com.cn/)；内置结构不宣称已获得2028官方大纲认证。
