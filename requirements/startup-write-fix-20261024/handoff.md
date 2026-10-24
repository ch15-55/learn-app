# 中心性能修复交接（进行中）

本线只在 `F:\学习app` 原位工作，分支 `task/startup-write-fix-20261024`，基点 `ce42d3c`。
正式基线仍为 2.0.25/code68，`dist/YanXu.apk` SHA-256
`b3a2ca13ae8ddf5eebcc743173d86e7fbf2e6c6624bc804198db199ddedd5255`，20,627,589 字节。
目前是代码备份快照，尚未完成性能验收、尚未发布，不覆盖正式包。

## 第一批范围

`StudyDao.versionById` 按既有主键查询；`putRecord` 在事务中只读取目标行。
相同 JSON 不写、不改时间戳；变化记录更新 description/createdAt/ruleVersion 并保留 undoJson。
初始化的单 id 存在检查、清空草稿的存在检查改为目标查询。
`StudySnapshot.record` 暂未改变，仍保持捕获快照内解析与错误兼容。

设备：新建独占 `yanxu-startup-write-fix-20261024` / emulator-5590，API33/x86_64，4 核、1536 MB，Asia/Shanghai。
使用 Temurin17，构建输出/cache 在 `build/startup-write-fix-20261024/`，不操作其他设备。

## 修前证据

对正式 2.0.25 运行原有非 UI 轮询 `StartupBusyProfileDeviceTest`，完整 3/期望3，删失0：

| 轮次 | 工作段 ms | initialize | rollover | plan | tasks |
|---|---:|---:|---:|---:|---:|
| 1 | 134786 | 379 | 72583 | 61640 | 957 |
| 2 | 168806 | 890 | 117606 | 50119 | 957 |
| 3 | 164022 | 778 | 110474 | 52584 | 957 |

原始日志：`build/startup-write-fix-20261024/baseline-official-225.log`、`baseline-official-logcat.txt`。
设备 base.apk 摘要已核对，见 `baseline-base-sha256.txt`。
这一组按当前真实时钟复现阻塞，不与旧报告的965任务或2.0.24数据合并。
后续修前/修后对照使用 `StartupWritePerformanceDeviceTest` 的同一份固定 JSON 档案、固定业务时间
2026-10-24 10:00；保留真实全任务/时段撤回记录。该测量尚在执行，不预填收益。

新增 `RecordLookupDeviceTest` 核对幂等、并发、元数据、坏JSON及主键执行计划；未运行时不记通过。
基线 APK 上只运行兼容旧 API 的测量方法，不运行依赖新 DAO 的契约方法。

## 存量错项说明检查

同工具 `python tools/check_option_explanations.py --json`：已读663单元，10道失败。
这是缺少错项理由的结构检查，尚无本轮查实的学术错误，未改原稿。
失败题号：

- h6-2026-10-23-math-002-s0-q4、q5
- h6-2026-10-26-math-004-0-1-q3
- h6-2026-10-27-cs-097-s0-q3、q4、q5
- h6-2026-10-27-cs-118-s0-q4
- h6-2026-11-05-math-012-0-1-q4
- h6-weekend-agent-3-q1
- h6-weekend-mcu-3-q4

原始 JSON 在本轮 build/。不把本批二轮0命中写成全库通过。

## 接手顺序与边界

先完成同档案第一批查询实测，再依剩余热点实施调度幂等和写入响应修复。
性能稳定后才接入 `6a609bda` 的二轮20卷；当前未改资产、缺卷门槛与正式版本。
原2.0.25升级9次成功不继承为本候选验收，偶发失败仍未定根因。
真机、Android16、TalkBack、真实模型与七天观察仍未验。
