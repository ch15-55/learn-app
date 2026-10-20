# A 线最终候选（2.0.12 / code55）

本文件是 A 线（实施、测试、发行）交出的**唯一候选**记录。B 线只读本文件与已提交的证据。

## 候选身份

| 项 | 值 |
|---|---|
| 分支 | `main`（远端 `origin` = https://github.com/ch15-55/learn-app） |
| 源码提交 | `837b373`（App 源码；随后的报告/文档提交不改 App 源码，不影响包身份） |
| 源码版本 | `app/build.gradle.kts` = **2.0.12 / versionCode 55**（沿用签名、包名 `cn.yanxu.study`，用户数据未动） |
| 正式包 | `dist/YanXu.apk`，19,050,616 字节，SHA-256 `3c969ded87058f9b05bf7dcba24588713ebfb9b53fd2c55b966b8b4bad67096d` |
| 安装包别名 | `dist/YanXu-debug.apk`（同一份 release 产物的历史别名） |
| 签名 | 沿用原证书 `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`（v2+v3） |
| 设备验证基线 | AVD `yanxu-205-review` / `127.0.0.1:5611`；安装后 `/data/app` 的 base.apk SHA-256 与构建产物一致 |

## 选择器最终语义

1. **整行可点**：知识点选择器的每一行是 `Role.Checkbox` 的可点区域，点标题、点复选框都只切一次状态。
2. **单一状态源**：选中状态只由行的 `toggleable` 管理；行内复选框是纯展示（不自己改状态），
   点击冒泡到行，父子不会各切一次。
3. **搜索可定位**：搜索框有明确无障碍标签；每行有稳定 testTag（`node-picker-row-<id>`），
   自动化按 tag 定位真实行，不靠文案。
4. **确定即关闭**：点「确定（N）」后写筛选**并关闭**选择器；取消不改变主面板筛选。
5. **筛选结果按规则重算**：保存的是规则（科目/节点/错因/难度/状态），不是题目副本；
   错题本里的「一键应用」chip 按保存记录 id 定位（复盘页背景里有同名 chip，不按 id 会点错地方）。

## 测试目标

- 设备 UI：`ClosureW01W05UiTest` 11 例（覆盖 W01 英语生词本链路、W04 第 45 个知识点、
  W05 保存/回填/应用多维筛选，以及 W02/W03 等既有用例）。
- 设备墙钟：`WallClockReconciliationTest` 2 例（四个时点重排对账 + 放不下的内容只在内部保留）。
- 设备重放/回归：`RealTimetableReplayTest` + `Deep177DeviceTest` 11 例。
- 设备进程重启：`ClosureW05RestartCheck` 两阶段（`phase=save` → 真 `am force-stop` → `phase=verify`），
  与 Activity 重建分开记账。
- JVM：`testReleaseUnitTest` 74 类 / 535 例。

## 已存在证据路径

| 证据 | 路径 |
|---|---|
| 缺稿口径审计（可复现，重算逐字节一致） | `requirements/evidence/2.0.12-wallclock-and-mapping/coverage-audit.json` |
| 延期后同快照映射（183 行） | `requirements/evidence/2.0.12-wallclock-and-mapping/coverage-mapping-after-defer.tsv` |
| 延期前映射（219 行，与原始扫描逐行一致） | `requirements/evidence/2.0.9-real-timetable/coverage-mapping.tsv` |
| 覆盖重算脚本 | `tools/coverage_mapping_audit.py` |
| 发行收口脚本 | `tools/finalize_212_release.py` |
| 本轮验收报告 | `requirements/acceptance-2.0.12-wallclock-and-ui-closure.md` |
| 发行清单（只描述真实产物） | `dist/manifest.json` |

设备侧原始日志与语义树截图留在本机 `_review/` 与设备
`/sdcard/Android/data/cn.yanxu.study/files/`（按 `.gitignore` 不入库）。

## 已知未验收项（不属于本轮）

- 真实 AI 链路：项目内没有授权 Key，不借 Key、不付费，真实模型调用与图片理解未验收。
- 用户完整英语范围（词表/真题篇目）仍缺；写入端已通但数据待补。
- 真实完成速度、七天观察、真机（OPPO/Android 16）、TalkBack、性能 p50/p95 未验收。
- `main` 上另有一路并行进程提交的 `LiveSchedule` 新特性（逾期任务排进当前空档）**不属于本轮范围**；
  它是本轮正式包的祖先提交，本轮设备与 JVM 套件是在包含它的包上跑的，如实记录，不算作本轮成果。
