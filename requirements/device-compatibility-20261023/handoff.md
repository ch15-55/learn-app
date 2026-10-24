# 2.0.23设备兼容性补验与待集成修复

## 范围与包身份

本线直接在F:\学习app操作，未建项目副本/worktree，未派Agent，未动他线emulator-5782、题稿、资产、版本与dist。
自有分支task/device-compatibility-20261023起点4bc2105；共享检出保持task/foundation-quiz-first10，以build内独立Git索引提交自有路径。

所有设备用例的产品均是正式2.0.23/66，完成采集闭环的批次装机base.apk前后SHA-256均核对为
`ee30cacd563c1073c13d28890129e58c54820db64e7bcbd35ba575947d38bf62`。
本线两个专用模拟器：API33/Android13、API36/Android16，AVD名分别yanxu-compat-20261023-api33与api36，端口5790/5792。模拟器合成数据不代表真机或真实七天学习。

## 已发现并处理

1. 正式包周末任务页显示“null / 周末拓展”。TalkBack冒烟截图实际复现，根因Components.kt的subjectNames未包含weekend。补WeekendCourses.SUBJECT_ID→PARENT映射；SubjectNamesTest对六门课程节点逐个断言名称，JUnit XML实读1/1例、失败/错误/跳过0。此源码补丁未装进正式包，待中心按下一批版本规则集成。
2. NavigationTest软键盘遮挡导致末步真实点击未命中：常规字首次1例失败，关闭实体键盘时显示IME后同包1例通过。现测试先清输入焦点、隐藏IME并等待insets关闭，保留真实performClick。
3. 两倍字号/横屏使用紧凑首页，不显示“把今天，学扎实。”。旧用例等待120秒失败，但库已有1039任务且onboarded=true。改等两种布局都在的AI入口，其后的任务完成、复习安排、草稿与主题断言保留。
4. 横屏复盘输入框不在LazyColumn首屏，旧测试直接查找失败。现先通过列表滚动找输入框，再输入并切页读回，不降低原断言。
5. 新设备证据工具拒绝真机/错归属、绑定装机APK、拒绝覆盖证据、拒绝把跳过当通过，配置在finally恢复。Android会把缺失font_scale重建为默认1.0：仅对此记录默认值规范化，其余恢复不符仍报错。采集先确认App有可操作节点，避免加载页“0标签问题”假绿。

## 最终复验与独立复算

| 配置 | 最终采信用例数 | 原始日志位置（均在build/device-compatibility-20261023/） |
|---|---:|---|
| API33常规竖屏 | 16/16 | api33-baseline/suite-01、02、04：9+2+4例；导航采用api33-soft-keyboard-final/suite-01的1例 |
| API36常规竖屏 | 16/16 | api36-baseline/suite-01～04 |
| API33两倍字号竖屏导航 | 1/1 | api33-font2-final/suite-01 |
| API36常规字号横屏导航 | 1/1 | api36-landscape-final/suite-01 |

这是10份选定套件日志、34次设备用例执行，含跨配置重复，不是34个独立用例。API33基础结果是保留15项首轮成功、修复测试适配后补跑导航的合并口径，不冒充一次性全套结果。

全轮实际读取原始日志16/16份、遗漏0；41次执行包含38次成功和3次历史失败。除按OK/Failures复算，还用独立正则逐行数INSTRUMENTATION_STATUS_CODE：成功38、失败3，各份与期望数一致。逐份路径、SHA-256、是否纳入最终矩阵和状态码计数见evidence.json。首次两倍字号批次因恢复工具报错未写summary，其2项成功也未计入最终矩阵。

最终三个配置都使用新测试APK，装机前后摘要均为`28f367001c95c7446440da021b2847a40a6d563ec718c7c5f2ec44e33d4352bb`。API36基础批及历史起始批使用正式包配套旧测试APK，摘要`86b70a7577f171867558982f3670a24ae32726c2e3d2b1664ed419e40d8e1606`。产品APK始终未换。

最终三个首页采集XML实读分别50、46、58节点，均有8个可操作App节点（以evidence.json按现文重算为准），未发现无标签或屏幕外可点击项；只覆盖这三个首页快照，未证明全App布局/读屏无缺陷。截图已人工查看大字号和横屏，正文可滚动、主要入口可见。

工具自测最终17/17、遗漏0，覆盖错误归属/真机、跳过、坏恢复、负坐标、空加载页等正反样本；自测原始输出tool-selftest.txt。SubjectNamesTest的XML实读1/1用例、六门课程逐个断言；不以整套JVM旧结果冒充本轮全量回归。

复算方法：对evidence.json的rows逐份读取其log、核SHA，并以`INSTRUMENTATION_STATUS_CODE:\s*(-?\d+)`提取状态；0为成功、-1/-2为失败，成功+失败应等于expectedTests，只有selectedForFinalMatrix为true的10份汇总到34。亦可导入tools/check_device_compatibility.py的check_output并按expectedTests复算；汇总JSON本身不是原始通过证据。

## Git与交付状态

- 工具首批：afc87546a1cbdfdfa2ca0299fac70e371e4df3ba，已推送并核远端SHA。
- 源码/测试修复：a51eccc21f332543ff502ebc43c325ba7ae18f9e，已推送并核远端SHA。提交前工具17/17、测试APK构建和目标单测成功，卫生/暂存检查0问题。
- 本页与evidence.json为最后文档批，最终分支头以git rev-parse task/device-compatibility-20261023和git ls-remote origin refs/heads/task/device-compatibility-20261023逐字核对；不把共享检出的HEAD当作本线分支头。
- 备份快照已交付；已测试范围仅上述正式2.0.23设备补验和名称补丁目标单测；**未发布任何新包**。正式包版本/字节/发行清单未动，也没有继承本轮补验给未构建的源码补丁。
- 中心接手先核上述分支差异并集成自有提交，保留其他线题稿。当前共享工作区保留Components.kt/NavigationTest.kt的本线改动，它们已在本线分支备份；不能把共享分支上的modified误判成未知归属或重复工作。产品名称修复在下一正式更新按VERSIONING.md统一升版、同包验收，本线不抢占其他线版本号。

## 资源收尾

两个自有模拟器均已核归属、恢复字号/旋转/键盘/无障碍配置后关闭；cleanup.json记录实际值。临时R:别名已解除。Q:仍指向本批build目录，供保留的两个AVD配置复用；不承载源码副本。SDK的API36系统镜像和两个build内AVD留作后续补验。未删除他人缓存/锁/设备，未留在飞构建或测试。

## 实测边界

API36首轮4套16/16例通过；API33首轮4套16例实读、1失败，其余15通过。首次失败和两次布局适配失败均保留在build/device-compatibility-20261023，不抹掉或归入最终通过数。
错题QuizRetryClosureTest包含独立订正、多选漏选、重复提交、同日不归档与合成三日期达标归档；合成三日期不是七天实学。

TalkBack14.2.0.618048417在API33确实绑定、touchExplorationEnabled=true，并截到焦点框；只做服务和焦点呈现冒烟。未录制/听辨语音，未验完整焦点顺序和所有页面，不宣称TalkBack完整验收。设置已恢复。

真机未连接；真实学习速度、连续七天使用、真实模型和板卡仍未验。七天方法继续用requirements/repository-closure-20261023/user-validation.md；不生成假学习记录，不提交私人ZIP。

JDK为EclipseTemurin17.0.20，构建只用build/device-compatibility-20261023/test-build及本线project cache。仅构建测试APK和目标单元测试，没有发布产品APK。首个Gradle命令漏release测试变体参数、第二次误用不存在的Espresso依赖均失败，日志保留；已用现有平台InputMethodManager修正，正确命令带-PyanxuTestBuildType=release，构建成功。
