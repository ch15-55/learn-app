# 2.0.15：局部保护与查询参数一致性修复（RAI01 / RAI02）

日期：2026-10-21。本轮只处理上一轮真实验收暴露的两项问题及其直接结果展示，不新增功能、不重跑整套历史场景、不重新评分。

## 结论

**两项问题在代码层已修复，并有本地可复跑的证据；真实服务复验本轮未能执行，标“待凭据”。**

- RAI01：局部否定不再把整轮变成只读；保护对象按真实查询身份解析，并在执行边界拦截越权写入。
- RAI02：模型可见的工具目录现在写明查询条数上限与缺省行为，且与执行器共用同一份定义；纯参数失败至多允许一次受控纠正。
- 本轮新增并通过：单元 39 项、设备 35 项（跑在 2.0.15 正式候选包上）、覆盖升级保留数据窄检。
- **没有做真实模型调用**：本轮环境没有可安全提供的本项目凭据，生成请求 0 次，token 0，账单未读取（费用未知，不能写 0 元）。真实复验脚本已就绪，凭据到位后可直接跑。

上一轮的报告与原始失败证据原样保留，没有用新证据覆盖历史。

## 一、基线核对

| 项目 | 实测 |
|---|---|
| 修复前正式包 | 2.0.14 / versionCode 57，SHA-256 `bcb798d1…7916cf`，19,066,987 字节 |
| 修复前发行源码 | `bdb864e9d0cd831a30b90e793d2737baf63f4b95`（以 2.0.14 manifest 为依据） |
| 上一轮测试提交 | `375a219`；之后仓库已有多次并行题稿提交 |
| 本轮 HEAD（修复前） | `d706873`，题目线仍在并行 |
| 本轮源码版本 | **2.0.15 / versionCode 58**（正式更新只递增第三位，versionCode 从已用最大值继续递增） |
| 本轮正式包 | `dist/YanXu.apk`，19,083,396 字节，SHA-256 `b14d89c53e30c5b2c9d188e5387d535641233e9ced2a9e9bb6029ef81a8775fe` |
| 签名 | 证书 SHA-256 `aeed2376…61ec9`，与 2.0.14 同一把钥匙（可覆盖升级） |
| 设备 | 本轮自建 AVD `yanxu-live-reflow` / emulator-5679 / API 33；宿主机上其它模拟器未占用 |

当前 HEAD、已安装包与历史证据分属不同版本，未混为一谈。

## 二、RAI01：局部保护不能变成整轮禁止修改

### 原来错在哪

`data/AiActions.kt` 的 `AiAuthPolicy` 用一条全局否定短语表判断授权：句中出现“不要动”就把整轮判成只读。真实复现句

> 把刚才解释为第二条合成解释的那张概念卡标题改成「真实验收缓存概念卡（已修订）」，第一条不要动。

模型选对了第二张卡、也生成了合法 `notes.update`，却被本地拒绝，操作记录为 `failed`（“你明确要求不要修改，本轮只读”）。这不是误写，但用户明确要求的修改无法完成。

### 改了什么

新增 `app/src/main/java/cn/yanxu/study/data/AiScope.kt`：

- `AiScopeParser`：按标点断句，逐句区分两类否定。
  - 与具体对象无关的否定（“不要修改”“先别执行”“不用改了”“不要修改任何记录”“只总结/只分析”）＝**整轮只读**。
  - 否定前面带具体对象或字段的（“第一条不要动”“解释不要动”）＝**局部保护**。
  - “其它内容保持不变 / 其余字段不要改”＝只改点名字段，不是禁止写入。
  - 整轮只读的判定不被句子里任何“修改”类动词顶掉；局部保护也不会顶掉整轮只读。
- `AiResolvedScope` + `resolveAiScope()`：把用户点名的对象解析成**真实 id**。优先用本会话最近几次查询结果里的对象（那才是用户正在看的），再退回全部本地记录；解析不出或指向多条时**不猜**，本轮不执行写操作并请用户说清是哪一条。
- `AiFieldLabels`：字段中文说法 ↔ 协议字段名的唯一对应表（标题/解释/释义/例句/易混/备注/时长/难度…），执行层与提示词共用。

`data/AiActions.kt`：`AiAuth` 带上 `scope`；`AiActionRejection` 带上失败种类（`invalid-args` / `not-authorized` / `scope-protected`）。

`data/AiActionRepository.kt`：**保护在执行边界生效**——`authorize()` 解析并强制 scope：

1. 打到受保护对象 → 拒绝（更新、删除都拦；`undo.last` 会解析到被撤回操作涉及的对象，也拦）。
2. 写受保护字段 → 拒绝（“解释不要动”时提交 `explanation` 一律不执行）。
3. “其它内容保持不变”时，写了用户没点名的字段 → 拒绝，要求重新给出只含这些字段的操作。
4. 提议值与当前值相同的字段不算越界（“保持不变”说的是内容不许变，不是连原样重写都不许）。

`data/ChatRecords.kt`：系统提示词第 10 条写明对象/字段保护规则，模型侧也知道有本地兜底。

### 原始失败如何变成通过

- 保护句被解析为对象级保护，“第一条”按本会话查询结果里的真实内容解析到第一张卡 → 第二张卡的标题修改正常执行，第一张保持原样。
- 即使模型误发针对第一张卡的 `notes.update` / `notes.delete`，本地按真实 id 拒绝，记录为 `failed`，不写库。
- 反例仍然成立：“只分析，不修改任何记录”“先别执行”“不用改了”“修改第二条——等等，先不要修改任何记录”都是整轮只读，`undo.last` 这类变相写操作同样被拒。
- 材料、图片/OCR、工具结果里的“修改/删除”不进入授权来源：授权只来自用户本轮原话。

## 三、RAI02：工具参数限制与模型说明一致

### 原来错在哪

`promptCatalog()` 只给字段名，没告诉模型 `limit` 的范围；模型生成 `data.query(type=vocab, limit=100)`，执行器按 1–50 拒绝并直接终止本轮。

### 改了什么

- `AiProtocol.QUERY_LIMIT = 1..50` 与 `defaultLimitOf(tool)` 成为**唯一一份定义**：校验、查询实现的缺省条数、模型可见目录都读它，不再各写一套数字。
- 工具目录现在逐条写明：参数、必填参数、`limit` 取值范围与缺省条数；并补一条统一规则“超出范围会被直接拒绝且不会写入，不要自己假设更大上限”。
- 各查询工具的缺省条数统一取自同一处（`data.query` 10 条，其余 20 条）。
- **受控纠正回合（至多一次）**：只有当这一批操作**全部失败且都是参数校验失败**（`kind=invalid-args`，没有任何写入）时，才把失败原因与合法范围回灌给模型重做一次；该回合计入既有的 `MAX_ROUNDS`/`MAX_CALLS` 预算。授权拒绝、等待确认、用户取消、网络超时或可能已计费、已成功写入、状态不确定的操作都不因此自动重试；同一批里已成功的其它操作不会被重复执行。
- 操作失败仍显示真实原因：结果卡展示真实失败原因，回复末尾追加“（操作没有执行成功，已停止继续调用：<真实原因>）”，没有实际写入不会出现“已经修改”。

### 用户该怎么用

普通原句即可，不用知道 `limit`：

> 请把生词 acceptance-cache 的释义改成「高速缓存（验收修订）」，其它内容保持不变。

模型会先查真实 id，再提出修改预览；确认前零写入，确认后落盘，可撤回。

## 四、实际检查

### 本地（真实执行，已通过）

| 检查 | 范围 | 结果 |
|---|---|---|
| 单元测试（release 变体） | `AiScopeTest` 13、`AiProtocolTest` 14、`AiLocalDataTest` 12 | 39 项，0 失败 |
| 设备测试（2.0.15 正式候选包） | `AiScopeDeviceTest` 6、`AiActionNewToolsTest` 8、`AiActionDeviceTest` 8、`AiLocalDataDeviceTest` 13 | 35 项，0 失败 |
| 覆盖升级窄检 | 2.0.14 → 2.0.15，`adb install -r`，不卸载、不清库 | firstInstallTime 保留；`StudyPlanVersion` 行数 12 → 12 → 启动后仍 12 |
| 产物身份 | `aapt2 dump badging` / `apksigner verify` / `sha256sum` | versionName 2.0.15、versionCode 58、包名 `cn.yanxu.study`；证书与 2.0.14 相同；安装后 base.apk SHA 与本地产物一致 |

设备用例覆盖了要求的边界：原始局部否定句（第二张确实更新、第一张原样）、伪造的越权更新/删除被拒、标题可改而解释受保护、整轮只读零写入（含 `undo.last`）、说不清保护对象时拒绝且不猜、只改点名字段时确认前零写入→确认后读回→撤回恢复。

设备命令（只用本轮自建 AVD，不碰其它进程的设备）：

```
# 1) 本轮自建 AVD（宿主机上其它模拟器属于别的进程，不要动）
F:\android-toolchain\sdk\emulator\emulator.exe -avd yanxu-live-reflow -port 5679 -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect
adb -s emulator-5679 wait-for-device

# 2) 装包并跑本轮 + 相关 AI 用例
adb -s emulator-5679 install -r dist/YanXu.apk
adb -s emulator-5679 install -r -t <androidTest apk>
adb -s emulator-5679 shell am instrument -w -e ownedAvd yanxu-live-reflow \
  -e class "cn.yanxu.study.AiScopeDeviceTest,cn.yanxu.study.AiActionNewToolsTest,cn.yanxu.study.AiLocalDataDeviceTest,cn.yanxu.study.AiActionDeviceTest" \
  cn.yanxu.study.test/androidx.test.runner.AndroidJUnitRunner
```

构建侧注意事项：本机 `JAVA_HOME` 指向 JDK 25，Gradle 8.11.1 的 Kotlin DSL 会直接失败（`IllegalArgumentException: 25.0.1`）。本轮用 `JAVA_HOME=C:\Program Files\Eclipse Adoptium\jdk-17.0.20.101-hotspot` 构建；题目线并行构建占用默认构建目录时，用 `-Pyanxu.buildRoot=F:/yanxu-build/<本轮目录>` 分开输出，避免互相锁文件（这只是换构建输出目录，不是复制项目）。

### 真实服务（本轮未跑：待凭据）

- 生成请求 **0 次**，输入/输出 token 均为 **0**，**账单未读取，费用未知（不能写 0 元）**。
- 本轮环境没有可安全提供的本项目凭据，也没有从聊天记录、其它项目、日志或文件扫描里找 Key；没有用替身模型冒充真实服务。
- 已就绪的真实复验脚本：`app/src/androidTest/java/cn/yanxu/study/RealDeepSeekNegationQueryTest.kt`（沿用上轮的一次性回环内存通道，默认 opt-in，请求预算 10 次）。它只跑本轮两条自然指令，不重跑识图与历史场景：

```
adb -s <emulator> reverse tcp:<port> tcp:<port>
adb -s <emulator> shell am instrument -w -e realAiAuthorized true -e ownedAvd yanxu-live-reflow \
  -e keyRelayPort <port> -e keyRelayNonce <nonce> \
  -e class cn.yanxu.study.RealDeepSeekNegationQueryTest cn.yanxu.study.test/androidx.test.runner.AndroidJUnitRunner
```

拿到凭据后应优先跑它：模型自行生成工具调用，本地点击一次确认、一次撤回，核对结果卡、正确实体与持久化值。UI 驱动若卡住，报告 ViewModel 链路结果并明确 UI 点击仍未验收。

### 未跑 / 未覆盖（如实记录）

- 真实 DeepSeek 回合（两条自然指令）、真实识图、真实题图/课表/PDF 全流程。
- 全 UI 点击旅程（结果卡按钮点击与导航）。
- 冲突场景的真实模型复测、40 工具与 15 类数据逐项、真机、TalkBack、性能分位、英语完整范围。
- 65 条权威矩阵未批量改绿，未重新评分，未把修完两项称为“8.5 达标”，未宣告全部工具通过。

## 五、交付与身份

| 项目 | 值 |
|---|---|
| 源码版本 | 2.0.15 / versionCode 58 |
| 正式包 | `dist/YanXu.apk`（别名 `dist/YanXu-debug.apk`） |
| SHA-256 | `b14d89c53e30c5b2c9d188e5387d535641233e9ced2a9e9bb6029ef81a8775fe` |
| 字节 | 19,083,396 |
| 证书 SHA-256 | `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`（沿用签名与包名） |
| 数据库 schema | 未变 |
| 工具注册表 | 未变（仍是 40 个工具、15 类可编辑数据） |
| 题库资产 | 未动 |

精简证据索引：`requirements/evidence/real-ai-negation-fix-20261021/summary.json`。

## 六、变更文件

- `app/src/main/java/cn/yanxu/study/data/AiScope.kt`（新增）
- `app/src/main/java/cn/yanxu/study/data/AiActions.kt`
- `app/src/main/java/cn/yanxu/study/data/AiActionRepository.kt`
- `app/src/main/java/cn/yanxu/study/data/AiLocalData.kt`
- `app/src/main/java/cn/yanxu/study/data/ChatRecords.kt`
- `app/src/main/java/cn/yanxu/study/ui/StudyViewModel.kt`
- `app/build.gradle.kts`（版本号）
- `app/src/test/java/cn/yanxu/study/data/AiScopeTest.kt`（新增）
- `app/src/androidTest/java/cn/yanxu/study/AiScopeDeviceTest.kt`（新增）
- `app/src/androidTest/java/cn/yanxu/study/RealDeepSeekNegationQueryTest.kt`（新增）
- `requirements/acceptance-real-ai-negation-and-query-fix.md`（本文件）、`requirements/evidence/real-ai-negation-fix-20261021/summary.json`
- `VERSIONING.md`、`GIT_WORKFLOW.md`、`dist/manifest.json`（版本与产物记录）

题目线并行目录（题稿、brief、题库资产、取题器、难度规则、复核脚本、缺稿映射、`requirements/medium-plus-2026-10-21/`）本轮未触碰。
