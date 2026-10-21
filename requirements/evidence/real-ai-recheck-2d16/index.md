# 证据索引：2.0.16 RAI01 / RAI02 真实 DeepSeek 复验（2026-10-21）

报告：[`../../acceptance-real-ai-recheck-2.0.16.md`](../../acceptance-real-ai-recheck-2.0.16.md)。
本索引只列**本轮实际产生**的证据；没有对应原始输出的结论不在这里。

## 1. 冻结输入

| 项 | 值 |
|---|---|
| 仓库 / 分支 | `https://github.com/ch15-55/learn-app` · `main` |
| 工作目录 | `F:\学习app`（未建副本、未建 worktree、未换分支） |
| 被测正式包 | `dist/YanXu.apk` · 2.0.16 / code 59 · SHA-256 `4dfa899af90d0468cd1954e69854333125850986d8a8636b364267b8aff58a4e` · 19,083,394 字节 |
| 发行产品源码 | `a39607ed1e814bec9d29107587d1b8ac8db429e6`（`a39607e..HEAD` 的 `app/` 无改动） |
| 设备 | 本轮自有 AVD `yanxu-int-restore` · `emulator-5690` · API 33 |
| 未接管 | `emulator-5610`（`yanxu-205-review`）——别的进程，全程未 stop / install / 清库 |
| 设备 `base.apk` SHA | 跑前 = 跑后 = `4dfa899a…58a4e`（与本地产物一致，App 未被替换） |
| 测试变体 | release 变体 androidTest（同一签名）；**只编译测试 APK**，未重建 App、未覆盖 `dist` |
| 模型 | `deepseek-flash`（`https://api.deepseek.com/chat/completions`） |
| JDK / 构建输出目录 | `C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot`；`F:\yanxu-build\int-restore-ui`（项目既有输出目录） |

## 2. 实际执行

| 项 | 值 |
|---|---|
| 复验脚本 | `app/src/androidTest/java/cn/yanxu/study/RealDeepSeekNegationQueryTest.kt`（**本轮未改动**） |
| 运行方式 | `am instrument -w -e realAiAuthorized true -e ownedAvd yanxu-int-restore -e keyRelayPort 5731 -e keyRelayNonce <一次性 nonce> -e class cn.yanxu.study.RealDeepSeekNegationQueryTest` |
| 结果 | **`OK (1 test)`**（15.8 s），两个断言均通过 |
| 生成请求 | **6 次**（上限 10，未触顶，未自动追加），全部 HTTP 200 |
| 用量合计 | prompt **16,998** / completion **1,207** / total **18,205** token（含全部工具回灌请求） |
| 参数纠正回合 | 0（本轮没有 `invalid-args` 失败） |
| 账单 | **未读取 → 实际费用未知**（不写 0 元、不写免费） |

逐请求用量、动作 ID/状态、关键值见
[`summary.json`](summary.json)（已脱敏：不含 Key，不含真实对话正文）。

## 3. 用例 → 场景映射

| 编号 | 原句 | 真实动作 | 结果 |
|---|---|---|---|
| T01 | 把刚才解释为第二条合成解释的那张概念卡标题改成「真实验收缓存概念卡（已修订）」，第一条不要动。 | `notes.query` → `notes.update`（id `c723726e-145c-421b-a581-ce397591307c`，状态 `done`，对象 `real-ai-neg-20261021-c2`） | 通过：目标卡标题已改，受保护的第一张原样、无更新/删除动作 |
| T02 | 请把生词 acceptance-cache 的释义改成「高速缓存（验收修订）」，其它内容保持不变。 | `data.query`（`real-ai-neg-20261021-vocab`）→ `data.update`（id `d81246c0-9127-443a-80f0-62fd50ca5648`，状态 `preview`）→ 确认 → 撤回 | 通过：确认前零写入，确认后只改 `meaning`，撤回后读回「缓存」 |

## 4. 凭据与保密

| 项 | 状态 |
|---|---|
| 通道 | 一次性回环内存 relay（`127.0.0.1` + 随机 nonce），Key 只在内存 |
| 落在源码 / 命令行参数 / 普通临时文件 | 否 |
| 落在报告 / 证据 / Git | 否（仓库扫描无命中） |
| 落在设备持久存储 | 否（本轮未用 App 的 Keystore 密钥） |
| 清理 | relay 进程已杀、端口已关、`adb reverse` 已撤、relay 脚本与日志已删（可恢复删除） |
| 合成记录 | 由脚本 `finally` 段按本轮标识清理；跑完 App 可正常启动 |
| 原始记录 | 留在本机 `$env:TEMP\real-ai-2d16-raw.json`（不含 Key，**不入库**） |

## 5. 覆盖边界（未跑 / 未覆盖，如实记录）

| 项 | 状态 |
|---|---|
| 聊天页结果卡按钮的真实点击（confirm / undo） | **未跑**（本轮走 ViewModel 入口 + 真实传输；点击层未验收） |
| 真实识图、多模态识别 | 未跑 |
| 其余 40 工具 / 15 类可编辑数据 | 未跑 |
| 全应用回归、单元测试 | 未跑（本轮无产品改动） |
| 物理设备 | 未跑 |
| 真实账单 | 未读（费用未知） |

## 6. 本轮不主张

只覆盖 RAI01 / RAI02 两条原句的真实复验；不扩写为 40 工具/15 类型全部通过；不宣告 8.5；
不改权威 65 条矩阵；不改写历史「当时未验收」的表述；不升版、不重建 App、不动 `dist`。
