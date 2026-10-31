# 本轮交接（改前检查点，未交付/未发布）

根会话 01a18fd1-cc35-79f2-aa91-7dc5b746dc65；沿用 task/reliability-20261031；原基线 ccb0f77ae8eed21e4ace4ec10dfa85e6beb2d215。三个子 AI 各管两文件与独立回执，不嵌套、不使用 Git/Gradle/模拟器；当前源码写入全部暂停，主控已统一完成改前测试。

## 已复现

- JVM 39/39 例、7/7 类、遗漏0；30通过、9失败、跳过0。A TimerSwitch 6/6、关联 SessionClock 6/6 均通过；B ReminderPolicy 8例中5过3失败；C MaterialSearch 11例中7过4失败；BackupLimits 3过、BackupSafetyRules 3例中2过1失败、BackupAttachments 2例中1过1失败。原断言保留，失败属于具体新回归。
- API33 四个备份定向回归4/4、失败4、跳过/遗漏0，原因分别是：当前3份180MiB+小字节PDF合计超过512MiB时恢复小档被安全副本总量拦截；事务失败的新安全档残留；等待新PDF复制开始（安全副本已完成）后取消仍残留安全档；合法校验清单携带的坏PDF描述被错误接受。
- 大夹具全部为PdfRenderer实开渲染过的合成PDF，逐份生成。设备为新建专用 yanxu-parallel-core-20261031-api33，console5794/adb5795，专用ADB5039，未重启共享ADB。
- 改前APK实际摘要见validation.json、before-inputs.json及before-installed-sha.txt。首次冻结错误要求重新构建仍等于上轮f8摘要，已复现查明为错误的工具身份前提；改为核对实际安装/本地摘要相等及七个生产文件未改，增加实际正例/错误旧摘要反例2/2。旧包证据不继承。

## 修复契约（主控决定）

D1：外部导出/恢复仍为512MiB总量，不能调大公共MAX_TOTAL_BYTES。仅应用私有目录内before-restore安全档使用由现有附件数量×单项容量+有限元数据容量推导的有限内部上限，仍执行路径、数量、单项、校验清单和引用校验；完整保留当前附件，不删学习资料、不降成元数据。相同档复制到外部仍按512MiB拒绝。空间不足应原样失败、原库不动。

D2：本轮安全档使用唯一文件名；数据库提交前失败/取消仅回收本次安全档及新文件，不删此前安全档；已提交后不回收安全档。成功保留当前加至多两份旧档，仍防时钟回拨误淘汰。

D3：备份边界严格解析PDF描述，缺记录/空数组是合法无PDF；坏JSON、null、非数组、数组null项显式拒绝，重写引用不静默保留坏描述。正常PDF身份、明确缺损名单和其他学习记录保持原语义。

A：现有五条主要计时规则正确，补跨日账本与重复flush组合一例，预计无需改生产TimerSwitch。服务落盘失败后切换的静态线索位于回执，未实测、不越界修改服务。

B：保持默认小时/静默/课程避让与文风。完整扫描同日课程链，默认忽略学校课仍保留个人挡期；最多查14个日期。14日都无窗口时明确不可用，只返回未来复查时间，不伪称已避开、不生成提醒文案，任务/到期复习统计仍按真实目标日期。Worker到点重排静态线索未实测、不改Worker。

C：按原文坐标做大小写不敏感查找；混合页码标记以命中前最近的有效标记定位，忽略0页，缺标记可使用真实已保存单页OCR页码，无可靠页码仍未知；来源身份和不上传/不调用OCR边界不变。

## 原始证据及复算

build/parallel-core-20261031/before-jvm.log、before-jvm-xml/（7份原XML）、before-device33.log、before-device33-logcat.log、before-inputs.json、checker-selftest.json。check_evidence.py正反控制4/4，unit与device均依据原XML/runner状态及具体失败原因校验，不能仅凭JSON摘要。

命令：gradlew :app:testDebugUnitTest 的七个 --tests 见before-jvm.log和后续最终交接；设备编译为 :app:assembleRelease :app:assembleReleaseAndroidTest -PyanxuTestBuildType=release，实跑4个LargePdfBackupDeviceTest定向方法，完整args在原主控工具记录。必要的新方法和异常信息均保留。

## 在飞与接手

当前无Gradle或设备测试在飞；专用API33 AVD仍开着供改后复用。A/B/C均暂停源码。接手第一步：核对本检查点、ownership和三回执后，放行B/C最小修复；主控实施D1/D2/D3，全部写入暂停后再统一测试。当前版本2.0.32/75继续同批补修、不再次升版；正式dist仍2.0.31。旧候选804 JVM/98设备例均为历史，不算本轮新代码证据。真机、真实档案、真实AI均未验/未授权。所有他人或未归属修改/未跟踪文件保持未暂存。

## 中间改后结果

主控定向JVM 41/41、7/7类，失败/跳过/遗漏0；新增2例验证私有安全档有限容量策略，不能把改前39分母改成41。三条线及主控已暂停源码。设备和集成尚未验证，不交付。原XML在after-targeted-41-xml/；C另将核对“真实单页OCR来源页优先于正文印刷页标记”这一个边界，先测试后修复；其他41例保持。
