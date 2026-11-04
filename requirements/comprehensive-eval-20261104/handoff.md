# 全面评测交接：comprehensive-eval-20261104

日期：2026-11-04（Asia/Shanghai）｜仓库：https://github.com/ch15-55/learn-app.git｜目录：`F:\学习app`

## 交付状态

本轮**实际执行**了构建、JVM、lint、内容审计、设备套件、真实 UI 旅程和性能采集。没有修改 App 源码、题库、旧断言、版本号、`dist/`、main、Tag 或 Release。

- 报告主体提交：`d850ac593bde10d39b1757297f10a0cf20f134b7`（7 个文件，1047 行；父提交 `3d0c3f6`）。
- 本分支 `task/comprehensive-eval-20261104`；共享检出仍为 `task/ce-fix-20261103`，共享 HEAD 未变。
- 报告主体提交是**已执行评测的文档备份**，不是 App 已测试候选，也不是正式发布。
- 原始日志、截图、备份 JSON、APK、脚本均在 `build/comprehensive-eval-20261104/`，不提交 Git；不要因文档已备份而删除它们。

## 被测身份

| 对象 | 版本 | 字节 | SHA-256 |
|---|---|---:|---|
| 重建 `app/build/outputs/apk/release/app-release.apk` | 2.0.33/76 | 20,843,529 | `f4398f8bb3a0fbdbf2f5d31de5a443d1288aaab489b61d408cf20134a6fc3bfd` |
| 交付 `dist/YanXu.apk` | 2.0.33/76 | 20,843,524 | `3f7811d3a9d5818d135f3f36a323fd11529e5e8f0aa40bee98482f7b092c8b3e` |
| 测试 APK | release androidTest | 2,178,297 | `e15083fb19ed93af87c2a45c5454e7b0b66a0141bcd56941b1182fa6fb71c782` |

重建包与 dist 有 206/206 条目同名；202 个业务/资源条目内容 SHA 相同；仅 `CERT.RSA`、`CERT.SF`、`MANIFEST.MF`、`version-control-info.textproto` 4 项不同。证书仍为 Android Debug，`aeed2376...`。

## 结果数字

- Release：BUILD SUCCESSFUL，49 任务，4m47s；首次因默认 JDK25 失败，JDK17 成功。
- JVM：115 类 / 938 例，失败/错误/跳过 0；115 XML 与 115 编译顶层 Test 类一一对应。
- lint：61 条 = 0 Error + 59 Warning + 2 Hint；无 Security 类别。
- 内容：514 定制卷 / 2570 题；150 通用节点 / 1500 题；4070 总题。结构错误 1（`math-050-c3` 与 `cs-114-c3` 跨学科重复题干）；25 份 `r6:` 卷不可达；514 份 reviewStatus 全为 pending。
- 覆盖：293 已排基础单元缺 96；306 全部基础缺 102；167 二轮缺 66；当前默认计划 132 任务中 114 绑定、5 无题稿、13 等真实词表、0 范围错误；冻结七天 42 任务中 36 有卷、6 等词表。
- 备份：30/30 正式、3/3 负包拒绝、235 项身份、4 个附件 SHA 一致；外部复算 0 问题，自测 6/6（5 项正反例 + 1 汇总）。
- 设备：44 例进入断言，40 通过、3 失败、1 工具阻塞；另有 14 例 setup 早退（3 无 runId + 2 日期漂移 + 9 缺 baseline），不计 App 失败。
- 性能：冷启动小档 538/582ms、近上限 524/709ms（各 10 次）；近上限搜索 356/374ms、保存 1873/2143ms、备份 3402/3729ms（各 3 预热 + 30 正式）；恢复峰值 Java 196.4MB/201.3MB（97.56%），PSS 243.7MB。

## 已确认问题/风险

1. **P1 内容覆盖**：96/293 已排基础单元缺五题卷；当前计划 18/132 任务没有卷（13 等词表、5 无题稿）。
2. **P2 不可达卷**：25/514 份卷 taskId 为 `r6:`，当前 `h6:` 匹配器永远命中不了；实际可用 489。
3. **P2 内容错放**：math-050 的 FIFO 页面置换题与 cs-114 重复；通用库当前生产可达性未证明。
4. **P2 发布安全**：Release 使用 Android Debug 证书，`app/build.gradle.kts:37-42` 明文签名口令。
5. **P2 内存风险**：近上限恢复 Java 峰值 97.56% 堆占用，30/30 成功但低内存设备风险未消除。
6. **P3 UI 避让**：2× 字号“本步小测”标题被底栏遮住一半；横屏首屏无小测；360×640dp 首页筛选行被底栏遮住一部分。
7. **P3 答案位置**：1803 道单选题中 37.6% 正确答案为 A；静态卷不运行时打乱。

详细证据、复现和验收方向见 `report.md`、`findings.json`、`coverage.csv`、`evidence-index.json`。

## 未验边界

真机/OEM、API36、真实 DeepSeek/OCR、自然通知/跨日/重启/低电量/时区、TalkBack、旧版覆盖升级、完整 UI 入口库存、长期学习收益、全库教材审定。模拟器结果不扩大为真机或长期结论。

## 工具/夹具问题（不计 App 缺陷）

- Journey 材料阶段 SAF 导出在 DocumentsUI 上 `systemTap(Downloads)` 失败；截图显示系统 `Save to` 抽屉已打开，但测试要求的 `roots_list` 祖先不存在。
- `CeFix20261103BackupDeviceTest` 硬编码 AVD 名以 `yanxu-ce-fix-20261103-` 开头；新建议本轮专用 AVD 后通过。
- `VocabularyContinuationDeviceTest` 固定要求 2026-11-03；把模拟器日期调到该日后通过。
- `UiEntryNavigationDeviceTest` 9/9 缺 baseline fixture 早退。
- `IntensiveAuditTableTest` 直接写 `requirements/evidence/intensive-20261021/audit-table.json/.md`；全量 JVM 会改写 tracked 工作区文件。本轮 preserved JSON 前后 SHA 相同，MD 运行前已是 M，未提交。
- 首次 Release 构建用默认 JDK25 失败；Kotlin 守护进程在沙箱 ACL 下无法写临时目录；ASCII 类路径转运文件首次被锁。均改用 JDK17 + in-process/no-daemon + 独立 LOCALAPPDATA 后通过，未改项目代码。

## 复算

```powershell
python -X utf8 requirements/comprehensive-eval-20261104/verify_report.py --self-test
python -X utf8 requirements/comprehensive-eval-20261104/verify_report.py
python tools/check_repository_hygiene.py
python tools/git_backup_check.py
```

实际复算：`build/comprehensive-eval-20261104/root/verification.json`，32/32 检查通过；证据索引 58/58 存在且 SHA 匹配；JUnit 115/938/0；lint 61/0 Error；backup 30/30 + 3 负包 + 235 身份。

## 在飞与保护

本轮构建、设备、采集无在飞任务；两台专用模拟器 `emulator-5800`/`5802` 已发出 `emu kill`。未使用、未停止 5794/5796（他线设备）。不创建 clone/镜像/worktree；不推 main、不改 dist、不建 Tag/Release。

保留：他线 4 份 tracked 修改、四份 Acceptance 未跟踪测试、`requirements/acceptance-20261102/**` 与既有未跟踪资料；均未暂存/提交/清理。

## 接手第一步

1. 核对本线 `task/comprehensive-eval-20261104` 的 Git 提交与远端 SHA，确认共享 HEAD/分支/暂存区未变。
2. 运行 `verify_report.py` 与 `check_repository_hygiene.py`，确认 `build/comprehensive-eval-20261104/` 原始证据仍在。
3. 若要继续修复：先读 `findings.json`，按 EV-01 内容覆盖→EV-04 发布安全→EV-05 内存/UI 的顺序；先补证再改代码，不用通用题凑数，不降低容量/断言标准。
4. 新任务线另建 `task/<slug>`；共享检出其他线作业时不得切分支；不得复制项目。
