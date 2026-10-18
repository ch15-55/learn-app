# 验证报告

## 1.6.0 · 2026-10-17

原审查的50项问题及4项风险均已落实修改，逐项说明和证据类型见 `requirements/remediation-status.json`；未列自动方法名的项目为源码走查，未宣称独立故障注入验证。另修复手机管控在应用窗口切换中的重复拦截。

- `testDebugUnitTest`：55项通过。
- 最终完整模拟器回归：46项全部通过，Android 13/API33，见 `dist/validation/1.6.0/device-tests.txt`。覆盖引导、导航、书籍任务、计网例题、成绩、草稿、后台计时、课程冲突、延期、通知、文案与手机管控。
- 实际APK覆盖安装：先安装原1.5.0建立低分完成、旧小测、照片、计时和手动安排，再覆盖安装本次1.6.0；2阶段均通过，数据保留。见同目录 `upgrade-seed.txt`、`upgrade-verify.txt`。
- `assembleDebug`、`assembleDebugAndroidTest`、`lintDebug`：通过；Lint为0错误、32条警告，完整内容见 `dist/validation/1.6.0/lint.txt`。
- `python tools/generate_quizzes.py`：150个节点、1500道题；`python tools/verify_curriculum.py`：150节点、无环依赖、84天参考数据、4项摸底通过。实际学习路线使用新的课表与书签计划。
- APK v2签名、16KB页对齐通过。最终APK：`dist/YanXu-debug.apk`，20,037,119字节，版本1.6.0（8）。
- SHA-256：`b660b19c1f30eec2c3db0660fd9c11550b991e50abc1d5ac7d7e147313b3990e`。
- 最终界面截图见 `dist/screenshots/1.6.0`；原1.5.0安装包及源码基线保存在 `dist/validation/baseline-1.5.0.apk`、`baseline-1.5.0.zip`。

首次完整验收有2项失败：引导点击时序、手机管控打开系统设置。已补充按钮就绪等待、修复重复延迟拦截并进行设置冷启动复测，最后完整46项重跑通过。首次结果仍保留在 `dist/validation/repair-acceptance-device.txt`，诊断及重跑日志同目录可查。

跨午夜计时以可控日期单测和后台服务测试验证，没有等待真实跨夜；未测试OPPO真机及Android16运行环境，实际后台通知到达时刻仍受系统调度影响。

---


## 1.5.0 后续严格审查 · 2026-10-17

发现50项问题，另列4项待验证风险；20个不同问题行为已通过独立Android探针复现。详见`requirements/student-usability-audit.md`和`dist/validation/audit-2026-10-17`。探针验证的是缺陷存在，不代表应用质量验收通过。此前的单项功能测试未覆盖这些跨流程矛盾。

本次仅产出审查材料，发布APK仍为原1.5.0，哈希未变。以下历史“通过”结论限于各自列出的测试场景。

## 1.5.0 · 2026-10-17

- `distApk`成功：版本1.5.0（7），19,618,035字节。
- 定向单元测试12项通过：GentlePlannerTest 7、TaskQuizTest 5。
- `python tools/voice_smoke.py`：21项模拟器测试通过，包括RepositoryIntegrationTest 17、NavigationTest 1、StudentVoiceDeviceTest 2、TaskQuizDeviceTest 1。真实通知栏截图、文案点击切换与通知跳转已核对。
- 验证200句文案在逐句切换、重新创建文案库后仍不重复；两组各100句，耗尽后停止切换。验证通知先于任务日期变更、同日不重复顺延、照片/计时/步骤/笔记保留、休息日不排任务、与手动任务同知识点不冲突、顺延记录备份、延期不虚增稳定完成天数。
- 首轮测试记录保留：休息日断言误计入未来任务、通知异步入队需等待，修正对应测试；引导的一次超时在最终完整重跑中未复现。最终结果见`dist/validation/1.5.0/voice-smoke.txt`（OK，21项）。
- APK v2签名与16KB页对齐通过。WorkManager的午夜处理在本轮以同一业务入口模拟日期验证，没有等待真实跨夜；OPPO后台限制与通知到达时刻仍需真机确认。
- SHA-256：`2df6f18dd143b56fd50313d606aad296fdd520e71dafdd572e1649b9ccf560ed`。

使用体验走查另见`requirements/student-usability-audit.md`，列明10项尚未解决的问题，与本次功能测试结果区分。

## 1.4.0 · 2026-10-17

- `distApk`：成功，版本1.4.0（6），APK 19,188,189字节。
- 定向单元测试44项通过：GentlePlannerTest 7、TaskQuizTest 5、DailyScheduleTest 11、PlannerTest 21。覆盖25分钟五线起步、逐日小幅增长、未完成/低分维持、上限、课程与休息避让、五步预算、59个本地知识点和354道例题页码。
- 模拟器17项通过：RepositoryIntegrationTest、NavigationTest、TaskQuizDeviceTest，以及单独重跑通过的ScheduleDeviceTest。覆盖旧安装替换预排、保留计时记录、5分钟任务备份、跨日取消未挣得的加量、任务卡片直接打开试题、满分判分/恢复/自评和本地资料阅读。首次界面截图测试因弹窗和底层页面同时存在两个滚动容器而失败，限定弹窗容器后重跑通过；原始记录保留。
- `python tools/schedule_smoke.py`：通过，并核对实际截图。课程日为2026-10-18，08:30–17:30程序设计综合实训，学习避开课程；纸书章节、5题测验、PDF第5–10页讲解及第8页例题均能打开。
- `python tools/verify_curriculum.py`：150节点、无环依赖、84天参考、4项摸底通过。
- APK v2签名及16KB页对齐通过；未连接OPPO真机，本次未重复全量Lint和与改动无关的手机管控测试。
- SHA-256：`76ec827283347fd20c6eaeb3f33be8e89ade95f3e48e2d874c98bed6dd99ac99`。

原始记录：`dist/validation/1.4.0`；修正后的截图测试输出：`dist/validation/schedule-smoke.txt`。当前截图：`dist/screenshots/schedule-*.png`。

## 早期版本验证记录

验证日期：2026-10-16（北京时间）。最终APK：`dist/YanXu-debug.apk`，19,537,755字节。

## 已执行并通过

| 检查 | 结果 |
|---|---|
| `gradlew.bat assembleDebug` / `distApk` | 实际编译并生成可安装Debug APK |
| `testDebugUnitTest` | 37项，通过 |
| `connectedDebugAndroidTest` | 14项，通过；Pixel 6模拟器，Android13/API33 |
| `lintDebug` | 无错误；保留兼容版本的依赖更新提示见dist/validation/lint.txt |
| `python tools/verify_curriculum.py` | 150个知识点、无环依赖、12周84天非空内容、4项摸底 |
| `apksigner verify --verbose` | APK v2签名有效 |
| `zipalign -c -P 16 4` | APK页对齐检查通过 |
| 最终APK界面检查 | 四页导航、任务详情和深浅色截图；修正深色模式状态栏对比度 |

模拟器测试前关闭Wi-Fi和移动网络，`dumpsys connectivity`显示`Active default network: none`。应用Manifest不声明INTERNET权限。

## 测试覆盖

- 引导：目标与日期输入、第一周任务生成、任务详情打开。
- Compose用户路径：开始/暂停计时、今日/计划/复盘/我的、知识树和深色模式。
- 单张与多张图片保存、订正标记、重新打开数据库后图片关联与有效时长保留。
- 练习需要证据或无照片说明；正确率与独立程度更新掌握和间隔。
- 错题归档与复习队列；重算预算保留带证据任务与历史，延期保留附件。
- 课表冲突拒绝、课程避让、单双周、休息日、重叠学习窗口、预算上限、唯一任务与确定性。
- ZIP备份、恢复预览不改数据、往返恢复与附件存在、拒绝目录穿越。
- JSON计划校验、预览不改数据、应用与撤销。
- 跨年与闰日、掌握覆盖决定阶段、不自动加量、同日练习不提升复习阶段。
- 政治启用后获得预算；C++薄弱基础不会因超过两周被丢弃。
- 使用中补测：滚动到第8天不漏排；摸底薄弱时先补前置；300分钟预算拆成合适微任务；连续步骤更新和提交保留进度。
- 用户课表：20组可见课程、36条规则，9月7日第1周；周六单周与15–16周例外、周日双周与15周例外；12周预排不与课程重叠，重复应用不增加重复课程。
- Compose专注入口使用可访问性动作进行状态验证；实际触摸操作由tools/usability_smoke.py另行验证，不把两者混为一项。
- 手机管控：QQ/微信包名与必要系统白名单、一小时到期、时钟与重启回退、三轮各自等待3秒及取消重置；模拟器真实触摸测试验证Chrome拦截、桌面/设置放行、QQ未安装说明与提前结束后放行。QQ/微信未安装，未验证实际消息收发。
- 1.2排程回归：用户截图的薄弱C++摸底情形仍获得数学60/C++40/英语20；复习计入本科目，三科按时段偏好分配；课程前后15分钟、任务间5分钟；当天不排过去时段，明天保留上午；忙碌日降量与15分钟晚间窗口的小余量回收；基础巩固持续生成且不虚构过去未完成任务的掌握。
- 任务步骤5项分钟数与15–60分钟任务总量严格相等，理解与练习产出不同；真实课表的2026-10-17截图场景与任务详情通过界面测试。
- 覆盖安装式规则升级：替换旧自动预排并保留原预排跨度、照片、手动时段及导入任务；下午重排保留已完成学习，不新增过去的时段。

## 实际限制与待验证

- 未连接OPPO真机，未执行Android16运行测试；compile/targetSdk36编译通过不代表已完成这两项验证。
- 手机管控依赖手动授权的无障碍服务，关闭授权、强停/卸载、厂商后台限制会影响拦截；未验证分屏、画中画及其他厂商系统界面，不能保证不可绕过的系统锁机。
- 相机、系统相册交互及OPPO后台通知行为仍需真机确认；模拟器数据测试使用真实图像文件验证附件保存、压缩、关联与恢复。
- 最终未强制把依赖升级到最新版本；固定版本组合已通过构建。
- 无自动数学批改、OCR、本地AI或录取概率预测。课表截图通过手动核对录入。
- 当前数据库版本1，结构见app/schemas；未来版本必须补充Migration和升级测试。

SHA-256：`2cae9c956b4ef3dd910b8082584531decf199369dc187a4921ee5215c4a2da1e`。

原始JUnit XML与Lint报告位于`dist/validation`，实际模拟器截图位于`dist/screenshots`；可复现命令与安装步骤见README.md。
