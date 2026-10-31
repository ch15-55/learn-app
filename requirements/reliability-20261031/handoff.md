# 2026-10-31 修复轮交接（设备验收进行中，未发布）

分支 task/reliability-20261031；基线 4487046；串行、无子 Agent。开工暂存为空、无相关已有修改，无空 checkpoint；无关既有修改/未跟踪文件保留。Git 快照、已测试候选、已发布分开。

## 已完成

- 共享 32MiB JSON、200MiB 附件、512MiB 总量规则，摘要/附件流式读写；保留清单、引用、只读预览、安全副本和事务，补强取消清理与偏好回滚。
- 安全副本支持空目标/未完成引导的真实状态，仅应用私有 before-restore 路径有此例外；外部空 ZIP 仍拒绝。时钟回拨也保留本次新副本和最多两份旧副本。
- 保存主动刷新和 Room 失效通知共用 25ms 队列；读取中来的新请求下一轮处理，保存回调等待对应状态。未整体重写 ViewModel。
- GitHub Actions 增加 :app:testDebugUnitTest 与 :app:lintDebug，无私人数据、签名或模型密钥依赖，只上传检查报告。远端运行未观测，匿名 Actions API 返回 404，不声称 CI 已通过。
- ARCHITECTURE 更新联网、密钥、容量和恢复边界；README/VERSIONING 候选入口同步，旧 2.0.29 验收明确历史身份。

## 当前候选与实测

2.0.32/75，app/build/outputs/apk/release/app-release.apk；SHA-256 04f07cd4beb3e39662d6fd989b76c42cafe546054c12884f720bec691896b731。包名 cn.yanxu.study、min26/target36、非 debuggable，原签名未换，装机 SHA 一致，产品输入 219/219 一致。dist 正式包仍 2.0.31/74，未覆盖、未发布、无 Release/Tag。

- JVM：106/106 编译测试类有 XML，803/803 例，失败/错误/跳过 0，遗漏 0；磁盘 XML testcase 与编译注解复算。
- lintDebug：0 错误、51 警告、2 提示；原始报告在 app/build/reports/。
- API33 自有 yanxu-reliability-20261031-api33 / emulator-5790：大 PDF 5/5、完整备份回归 7/7；性能、刷新竞态、七天绑定、真实系统选图各 1/1，当前 16/16，失败/跳过 0。
- PDF 实测 32MiB−1、32MiB、32MiB+1、200MiB−1、200MiB，全部实际渲染及导入→导出→预览→恢复；SHA、1 页、引用和学习身份一致。另覆盖超限导入、7 类坏包/容量反例、4 阶段取消、事务回滚、空目标及私有/外部空包区别。
- 七天分母固定 42，35 有效五题绑定并实际作答、7 缺卷，JVM/Room 任务集合一致，复绑不改历史成绩。7 个英语词汇/词根任务缺已核实具体讲解、练习和词表范围；可确认范围的缺卷任务 0，新增卷 0。不代表真实用户档案覆盖率。
- 每档 3 预热+10 正式。小档保存中位数 30.709→36.342ms，长期 306.847→85.392ms；正式整库读取小档 20→10、长期 21→10（原实现含一次周期额外读取）。原始数组保留，不报 p95 或普遍提速比例。宿主未完全隔离，单独 snapshot 的差异也不能全归因于本轮代码。

## 原始证据与复算

口径见 protocol.md。原始物均在 build/reliability-20261031/ 或正常模块 build，Git 仅保留精简公开结论。临时 checker 正例/故意反例自测 4/4，PDF 夹具有效/损坏控制 2/2。

- candidate-v3-build.log、unit-v3-results.json；JVM 原始 XML 在 app/build/test-results/testDebugUnitTest/。
- 最终核心日志前缀：large-pdf-v3-33、backup-v3-identity33、perf-v3-final33、race-v3-final33、quiz-v3-final33、picker-v3-final33，各有原始 .log、-logcat.log 与 -result.json。
- device33-final/ 下有 large-pdf-results.json、quiz-binding-results.json、perf-final-*-results.json；baseline 在 device33/perf-before-*-results.json。完整原始数组、相同档案 SHA 见 perf-final-comparison.json。
- python -X utf8 build/reliability-20261031/check_evidence.py unit / provenance / perf，或 instrument <原始日志>，均依据磁盘现文复算。

## 失败过程（各自身份保留）

1. 初次 instrumentation 编译无 BuildConfig，改为安装 flags；baseline-build.log 保留。
2. v1 备份 6/7：空目标安全副本自检拒绝；已修复并增加专门正反例。
3. 重启 AVD 时钟回拨，v2 大 PDF 3/5：新副本被旧未来时间文件淘汰；最终产品已修复。v3 原备份检查器按最大 mtime 误选旧副本，5/7；改为本次新增的唯一身份、断言未弱化，最终 7/7。
4. 首次选图被 System UI 无响应对话框阻断，未记通过；重启自有 AVD、构建结束后，最终真实 Photo Picker 1/1。

## 在飞与接手

在飞：API33 AI 假传输、聊天/适配/PDF/小测/备份 UI 回归。待执行：覆盖升级和真实进程终止读回、API36 关键流程及可行的 TalkBack 补测。接手第一步：核对当前 UI 批次日志与 AVD 归属，继续串行，复核最终产品字节不变后更新交接并推送核 SHA。

未验：真机、厂商后台、真实模型/识别准确率、真实用户档案覆盖率和长期观察，不作为本轮模拟器交付前提。
