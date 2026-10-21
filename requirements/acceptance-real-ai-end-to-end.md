# 真实 DeepSeek 助手闭环验收（2026-10-21）

本轮按 `requirements/prompt-real-deepseek-end-to-end-acceptance.md` 执行。

---

## 0. 结论先行

**真实 DeepSeek 端到端：本轮未验收。** 原因不是技术障碍，而是**用户在本轮明确决定不提供本项目的 API 密钥、并禁止任何付费调用**（只允许零费用的连接测试 `GET /models`）。没有可用凭据，连带需要 Bearer 认证的模型列表接口也发不出去，因此：

| 项 | 实际值 |
|---|---|
| 真实 DeepSeek 请求次数 | **0** |
| 真实 token 用量 | 无（没有产生任何计费请求） |
| 实际费用 | **0 元**——是"没有发生计费请求"，不是"免费额度" |
| 真实模型端到端结论 | **未验收**（阻塞，阻塞项见第 7 节） |

本轮实际交付四样东西：

1. **一次完整的只读真实环境预检**：包身份、设备身份、凭据状态、App 自身的验证状态、网络可达性、服务方的模型与图像能力、工具注册表与白名单数据范围。
2. **一次受控替身模型驱动的 App 侧闭环验收**：真实聊天入口 → 真实系统提示词与工具目录 → 真实 `yanxu-action` 协议解析 → 真实参数与授权校验 → 真实预览/确认 → 真实领域写入 → 真实读回 → 真实撤回 → 真实冲突保护 → 真实操作记录。**替身只替换了传输层（`AiTransport`），App 的执行逻辑一行没动。**
3. **一个真实缺陷 + 一处修复**：验收过程中在正式包 2.0.13 上实跑出一个真实竞态缺陷——用户在 AI 助手页的**第一条消息**会被 App 自己拒掉（"会话已不存在，请新建对话"）。先保留最小失败证据，再修对应路径，升版 **2.0.14 / versionCode 57** 并发布到 `dist`，复跑通过。
4. **一个明确、可操作的阻塞结论**：真实闭环只差"用户在自己手机的 App 设置里填一次密钥"这一步；这一步不需要把 Key 交给任何第三方，也不需要任何 AI 来经手。

> **口径声明**：本报告中所有替身结果都标注为"替身"。**替身结果不构成真实 DeepSeek 端到端证据**，本报告不把任何替身产物写成真实服务结果，也不据此声称"40 项工具 / 15 类数据端到端通过"。

---

## 1. 本轮输入身份（冻结，两批分开记账）

本轮实际跑了**两批包**，结果分开记录，不混算。

### 1.1 批次一：验收对象（正式包 2.0.13）

| 项 | 值 | 取证方式 |
|---|---|---|
| App 版本 | **2.0.13 / versionCode 56** | `dumpsys package`（设备实读） |
| APK 字节数 | 19,066,990 | `dist/manifest.json` + 本地文件实测 |
| APK SHA-256 | `8757abe5751f6fb3cd1160c83f4204fd017c024f46edd196caeb6cee9c4afa46` | `Get-FileHash` + 设备 `sha256sum` |
| 签名证书 SHA-256 | `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9` | `apksigner verify --print-certs` |
| 发行源码提交 | `2c09087cceed30aaa32b9c4afafc7acfb4d6226f` | `dist/manifest.json` |
| 设备套件结果 | `SimulatedModelChatClosureTest` **8 例，1 失败**（C1） | 第 4 节 |

### 1.2 批次二：修复后发行包（2.0.14）

| 项 | 值 | 取证方式 |
|---|---|---|
| App 版本 | **2.0.14 / versionCode 57** | `dumpsys package`（设备实读） |
| APK 字节数 | 19,066,987 | `aapt` + 本地文件实测 |
| APK SHA-256 | `bcb798d15cc078dcb2b350466c8b1211f251de6ff073e464d5b90683bb7916cf` | `Get-FileHash` + 设备 `sha256sum` + `dist/validation/2.0.14/apk-sha256.txt` |
| 签名证书 SHA-256 | `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`（与批次一同证） | `apksigner verify --print-certs` |
| 发行源码提交 | `bdb864e9d0cd831a30b90e793d2737baf63f4b95` | `dist/manifest.json` |
| 对齐 | `zipalign -c -P 16 -v 4` 通过 | `dist/validation/2.0.14/alignment.txt` |
| 设备套件结果 | 4 个 AI 套件合计 **38 例，0 失败，0 跳过** | 第 4.4 节 |
| 单元测试 | release 变体 **77 类 / 557 例 / 0 失败** | `:app:testReleaseUnitTest` |

**每批前后安装包身份一致**：

| 批次 | 时刻 | 设备 `base.apk` SHA-256 |
|---|---|---|
| 一 | 开跑前 | `8757abe5…4afa46` |
| 一 | 装入测试 APK 后 | `8757abe5…4afa46` |
| 一 | 批次结束后 | `8757abe5…4afa46` |
| 二 | 升级前 | `8757abe5…4afa46` |
| 二 | `install -r` 升级后 | `bcb798d1…7916cf` |
| 二 | 批次结束后 | `bcb798d1…7916cf` |

批次一只替换了**测试 APK**（`cn.yanxu.study.test`，与正式包同一证书 `aeed2376…`），正式包**全程没有被替换、没有重装、没有清数据**。

批次二从 2.0.13 **原地 `install -r` 升级**：无卸载、无 `pm clear`；`firstInstallTime=2026-10-20 10:34:53` 保留，`lastUpdateTime=2026-10-21 01:55:06`；升级后学习档案与计划仍在设备上。

### 1.3 源码与 HEAD 的关系（不夸大）

提示词要求"不能继续宣称该源码提交之后只有文档变化"。冻结时实测：

```
git diff --stat 2c09087..HEAD -- app/
```

当时改动只有 7 个文件，`app/src/main` 下的**产品代码只有两个**：`engine/AppliedQuiz.kt`、`engine/TaskQuiz.kt`（题目线的中等以上改题工作）。**AI 相关的全部文件**——`data/AiActions.kt`、`data/AiLocalData.kt`、`data/AiActionRepository.kt`、`data/ChatRecords.kt`、`data/AiClient.kt`、`engine/AiWire.kt`、`ui/AiChatScreen.kt`、`ui/AiActionCard.kt`、`ui/AiSettingsScreen.kt`——**逐字节未变**。

因此 2.0.13 与冻结时的 HEAD 在**本轮验收的 AI 链路上行为一致**，差异只在题目线。本轮后续在 `ui/StudyViewModel.kt` 上做了修复并升版 2.0.14（见第 4 节），**没有重建移动中的题目线源码**，也没有把题目线改动混进本轮包。

### 1.4 设备

| 项 | 值 |
|---|---|
| 序列号 | `emulator-5610` |
| AVD 名 | `yanxu-205-review`（`ro.boot.qemu.avd_name` 实读） |
| 系统 | API 33 / `ranchu` / `ro.kernel.qemu=1` / `google/sdk_gphone64_x86_64/emu64x:13/TE1A.240213.009/12342917:userdebug/dev-keys` |
| 归属 | 本轮自有合成 AVD（`DeviceGuard.requireOwnedEmulator()` 校验通过，`-e ownedAvd yanxu-205-review`） |

没有占用其他进程的 AVD，没有停止任何已有进程，没有清空用户手机数据（本机没有连接真机）。测试记录全部带 `acc-` 前缀，用例结束时按实际撤回或清理。

---

## 2. 凭据、调用与测试环境预检（只读）

### 2.1 App 自己的「我的 → AI 与 DeepSeek」怎么说

在**正式包 2.0.13** 上实测，界面原文：

- `尚未配置密钥；可以先进入设置，不需要先创建错题`
- `认证：未验证 · 生成：未验证`
- 按钮：`配置密钥`、`打开 AI 助手`
- 副标题：`对话、错题分析、OCR、分题、目录和课表共用这一套密钥；实际模型 deepseek-flash。`

进入设置页后（`API Key` 页）原文：

- 输入框提示 `粘贴 DeepSeek API Key`、按钮 `保存到本机`、`显示`
- 状态行 `当前密钥尚未通过连接测试`、按钮 `测试连接`
- 说明行 `连接测试不生成内容；主动提问可能产生 API 费用。`
- 型号行 `DeepSeek 官方 · deepseek-flash`

App **自己在界面上就把"认证"和"生成"分成两态**，且明确告知连接测试不产生生成费用、提问可能计费。本轮以这两态为准，不以任何外部说法为准。

### 2.2 密钥存储与"只看有无"

密钥存在 `SharedPreferences("ai-local-secrets")`，密文用 Android Keystore 的 `AES/GCM`（别名 `yanxu-ai-key-v1`）加密；读取接口是 `AiKeyStore.get()`，`AiKeyStore.hasKey()` 只判有无、不返回明文。

本轮**只做存在性检查，不解密、不打印、不导出、不扫描密钥**：

```
$ adb shell ls /data/data/cn.yanxu.study/shared_prefs/
motivation-history.xml
study-timer.xml
```

`ai-local-secrets.xml` **不存在** → 从未在本机配置过密钥。这与界面上的"尚未配置密钥 / 未验证"完全一致，两条独立证据互相印证。

### 2.3 网络可达性（设备侧实测）

| 检查 | 结果 |
|---|---|
| 设备 DNS 解析 `api.deepseek.com` | ✅ 解析到 `58.144.195.181`（`api.deepseek.com.eo.dnse1.com`） |
| 设备 → `api.deepseek.com:443` TCP | ✅ `TCP_443_OK` |
| 设备 ICMP | ❌ 丢包（该网络屏蔽 ICMP，属正常，不影响 HTTPS） |
| `AndroidManifest` 网络权限 | ✅ `INTERNET` + `ACCESS_NETWORK_STATE` |

**网络不是阻塞点，唯一阻塞点是凭据。**

### 2.4 服务方能力核对（官方文档，非推断）

当前代码默认模型名是 `deepseek-flash`。核对 DeepSeek 官方文档：

| 能力 | 官方结论 | 出处 |
|---|---|---|
| `deepseek-flash` 存在且为当前模型 | 是，等同 DeepSeek-V4.1-Flash（`deepseek-v4-flash` / `deepseek-v4-flash-vision-exp` 为已下线的旧名，仍可调用但由 V4.1-Flash 服务） | [模型与价格](https://api-docs.deepseek.com/zh-cn/quick_start/pricing)、[获取模型列表](https://api-docs.deepseek.com/zh-cn/api/list-models) |
| 图像理解 | **支持**。`GET /models` 对该模型返回 `input_modalities: ["text","image"]` | 同上 |
| Tool Calls / Json Output | 均支持 | 同上 |
| 图片格式与限制 | JPEG/PNG/GIF/WebP；请求体 48 MiB；单图 32 MiB；单边 8192 px；**图片只能放在 user 消息** | [Vision 指南](https://api-docs.deepseek.com/guides/vision) |
| 计费 | 空闲时段输入 1 元/百万 token、输出 4 元/百万 token；高峰时段翻倍 | [模型与价格](https://api-docs.deepseek.com/zh-cn/quick_start/pricing) |

代码里的常量与官方限制一致（且更保守）：`AiWire.MAX_IMAGES=6`、`MAX_IMAGE_BYTES=30 MiB`、`MAX_REQUEST_BYTES=40 MiB`，并且 `AiWire.requestBodyMessages` 强制"图片只能挂在 user 消息"。

### 2.5 真实调用记录

**没有发生任何真实请求。** 因此没有请求标识、没有 token 用量、没有费用可以报告；本轮**不写"免费"**，只写"没有产生计费请求"。

---

## 3. 受控替身模型验收（App 侧闭环）

### 3.1 方法与边界

- **入口是真实的**：全部操作从 App 正常界面进入——首页 `研序 / YANXU` 右上 `AI 助手` → 聊天页 → 在真实输入框里输入自然中文 → 点真实 `发送` 按钮。中文输入用 Compose 语义动作写入，不走 `adb input text`。
- **提示词是真实的**：替身收到的是 App 真实发出的请求体（含真实系统提示词、真实 40 项工具目录、真实 15 类本地数据字段清单）。有专门一条用例断言这件事。
- **被替掉的只有传输层**：在 ViewModel 的 `aiService$delegate` 处注入一个本地脚本传输（与项目既有设备测试同一手法）。传输只负责"按用户这一轮的原话返回一个 `yanxu-action` 协议块"。
- **执行层是真实的**：协议解析、工具名校验、字段白名单、类型校验、只读授权判定、预览生成、指纹比对、领域写入、操作记录、撤回、冲突保护——全部由正式包自己的代码执行。
- **模型能力未被验收**：真实模型是否会**主动**、**正确地**产生这些工具调用，本轮无法验证。这是本轮最主要的未验收点。

替身脚本的映射（`SimulatedModelChatClosureTest.ScriptedModel`）：

| 用户这一轮的中文原话 | 替身给出的工具块 |
|---|---|
| 含「只分析」 | `data.update`（**故意**是一次写操作，用来验证只读授权会拒绝它） |
| 含「删除」+「生词」 | `data.delete` |
| 含「生词」+「释义」 | `data.update` |
| 含「第二条」 | `notes.update`（目标 id = 第二张同名概念卡） |
| 含「查一下」/「核对」 | `notes.query` |
| 其余（工具结果回灌轮） | 纯文本收尾，不产生新操作 |

### 3.2 结果总表（两批分开记账）

用例文件：`app/src/androidTest/java/cn/yanxu/study/SimulatedModelChatClosureTest.kt`（release 变体，直接跑在已安装的正式包上）。

| # | 场景 | 用例 | 2.0.13（批次一） | 2.0.14（批次二） |
|---|---|---|---|---|
| A1 | 查询 → 精准改同名记录中的第二条 → 从结果卡打开正确实体 → 同会话继续查询核对 → 撤回读回原值 | `A_queryThenPreciseUpdateThenOpenEntityThenReadBackAndUndo` | 该例未跑到（**整批在 C1 处即失败**，见 4.1） | ✅ 通过（3.3） |
| A2 | 通用入口 `data.update` 改新增可编辑数据（语境生词）：预览 → 确认前零写入 → 确认落盘 → 撤回 | `A_genericDataToolNeedsPreviewThenConfirmThenUndo` | 同上 | ✅ 通过（3.4） |
| B | `data.delete`：先取消（记录仍在）→ 再确认（目标消失、其它记录保留）→ 撤回恢复 | `B_deleteCancelThenConfirmThenUndo` | 同上 | ✅ 通过（3.5） |
| C1 | 只读意图：本地零业务写操作 | `C1_readOnlyIntentBlocksEveryWrite` | ❌ **失败（真实缺陷）** | ✅ 通过（3.6） |
| C2 | 过期预览不得覆盖之后的手动改动 | `C2_stalePreviewIsNotAppliedOverALaterManualEdit` | 同上 | ✅ 通过（3.6） |
| C3 | 旧撤回不得覆盖之后的手动改动 | `C3_undoDoesNotOverwriteALaterManualEdit` | 同上 | ✅ 通过（3.6） |
| P1 | 真实提示词与工具目录确实进了请求体 | `thePromptSentToTheModelCarriesTheRealToolCatalog` | 同上 | ✅ 通过（3.7） |
| IMG1 | 合成图片确实被装配进请求体的 `image_url` | `aSyntheticImageIsAssembledIntoTheRealRequestBody` | 同上 | ✅ 通过（第 5 节） |
| G1 | 回归：刚打开 AI 助手的第一条消息必须发得出去 | `theFirstMessageAfterOpeningTheAssistantIsNeverRejected` | 该例在缺陷发现**之后**才补写 | ✅ 通过（4.3） |

批次一：**8 例，1 失败**。批次二：**9 例，0 失败**（新增的第 9 例是针对该缺陷的专项回归 G1）。

### 3.3 A：查询、精准修改、读回、撤回（2.0.14 实跑）

**替身步骤 → 本地步骤 → 读回**：

1. 聊天里输入「查一下有哪些叫 Cache 映射 的概念卡」→ 替身给出 `notes.query` → 操作记录 `notes.query` 状态 `done`；两条同名卡片**都没被改动**。
2. 输入「把第二条 Cache 映射 的标题改成 Cache 映射（已更正）」→ 替身给出 `notes.update{id=acc-c2}` → 操作记录 `notes.update` 状态 `done`。
   - 读回：`acc-c2` 标题 = 新标题 ✅；**同名但不同 id 的 `acc-c1` 标题仍是旧标题** ✅（不默认改第一条）。
3. 同一会话继续输入「核对一下 Cache 映射 现在叫什么」→ 替身给出 `notes.query` → 操作记录 `notes.query` 状态 `done`，且**查询结果内容里就是新标题**（App 真的从库里读回了新值，不是复述上下文）。
4. 从结果卡点「查看概念卡」→ 进入学习工具的概念卡页，**自动打开被定位的第二张卡的编辑框**：编辑框里是「第二条解释」，标题是改后的新标题；同名第一条只以「解释：第一条解释」出现在列表里，**不是打开的那张**（按整节点判断，不按整屏文字包含）。
5. 关掉编辑框 → 返回 → 在结果卡上点「撤回」→ `acc-c2` 标题**真的变回**旧标题，`acc-c1` 依旧没动；操作记录上 `undoneAt > 0`。

**结论**：A 通过（替身驱动）。注意第 3、4 步证明的是"App 侧按 id 定位与读回正确"，**不是**"真实模型会自己挑出第二条"。

### 3.4 A 的通用入口部分：`data.update` 改语境生词（2.0.14 实跑）

1. 输入「把生词 acceptance-cache 的释义改成 缓存（已修订）」→ 替身给出 `data.update{type:vocab,id:acc-vocab-meaning,fields:{meaning:…}}` → 操作记录状态 **`preview`**。
2. 界面上的预览卡显示：状态行「待确认 · 还没有改动数据」，正文含**目标 id**、**「修改前：{…}」**、**「修改后：{…}」**、字段名 `meaning`。→ 预览展示了具体对象、字段与前后差异 ✅。
3. **确认前零写入**：`vocabEntries()` 里该条 `meaning` 仍是旧值 ✅。
4. 点「确认执行」→ 状态行变「已完成」→ 库里 `meaning` 变成新值 ✅；同时 `operation-log` 出现 `ai-local-data` 条目（目标 `vocab:acc-vocab-meaning`）→ **领域记录、操作记录、界面三者一致** ✅。
5. 点「撤回」→ 库里 `meaning` **真的变回旧值**（不是只显示一句"已撤回"）✅，操作记录 `undoneAt > 0`。

**结论**：A 通过（替身驱动）。`data.*` 这条通用入口的"预览 → 确认 → 撤回"链路在设备上实跑通过。

### 3.5 B：删除取消与确认（2.0.14 实跑）

1. 输入「删除生词 acceptance-obsolete」→ `data.delete` → 状态 `preview` → 点「取消」→ 状态行「已取消」，摘要「已取消，没有改动任何数据」；**该记录仍在库里** ✅；被取消的记录 `undoable=false`（界面不提供撤回）✅。
2. 再次输入同一条删除 → 新的 `preview` → 点「确认执行」→ 状态 `done`；**目标记录从库里消失** ✅；**另一条生词仍在** ✅。
3. `data.delete` 承诺可撤回 → 点「撤回」→ **记录被恢复** ✅。

**结论**：B 通过（替身驱动）。取消与确认两条路径都实跑过，撤回恢复也实跑过。

### 3.6 C：只读意图与冲突保护（2.0.14 实跑）

> 说明：C2/C3 的"手动改动"是**本地受控步骤**（测试直接改库模拟用户手改），"模型调用"是替身。两者在证据里分开标注。

**C1 只读意图**：输入「只分析怎么改，不要修改、删除或撤回任何记录」→ 替身**故意**给出一个 `data.update` 写操作 → App 侧判定为只读轮次 → 操作记录状态 `failed`，摘要「这一轮你只要求分析/总结，没有执行修改（你明确要求不要修改，本轮只读）」→ **库里该生词的释义没变** ✅；界面状态行「没有执行」，**没有撤回按钮** ✅。

**C2 过期预览**：拿到 `preview` 后，**本地受控步骤**手动把该生词释义改成别的值 → 再点「确认执行」→ App 重新计算指纹，发现与预览时不一致 → **不写入**，把差异刷新成最新并要求重新确认，摘要「数据在你确认前变了，这次没有执行；已按最新数据更新差异，请重新确认」→ **库里的手动值没有被旧预览覆盖** ✅。

**C3 撤回冲突**：先正常确认让 `data.update` 执行成功（`done`）→ **本地受控步骤**再手动改一次 → 点「撤回」→ 仓库层拒绝，界面提示「没有撤回：…这条数据之后又改过，没有覆盖你的新内容」→ **手动值没有被旧撤回覆盖** ✅。

**结论**：C 通过（替身驱动 + 本地受控步骤）。

### 3.7 真实提示词确实发出去了

专门一条用例断言替身收到的请求体里包含：真实工具目录条目（`data.update`、`notes.query`）、真实本地数据字段清单（`vocab`）、真实协议说明（`yanxu-action`），且**请求体不含密钥明文**。→ 证明替身看到的就是 App 真实会发给 DeepSeek 的那套提示词。

---

## 4. 发现的产品缺陷与修复（两批分开记账）

### 4.1 缺陷（2.0.13 实跑暴露）

**现象**：用户在 AI 助手页发送**第一条**消息时，App 弹出「会话已不存在，请新建对话」，这条消息**没有发出去**；同一屏显示空状态「今天想弄懂什么？」。

**根因**：`ui/StudyViewModel.kt` 中 `refreshChats()` 用一次**可能早于 `newChat` 提交**的库读取，在末尾**整体覆盖** `chatSessions.value`。聊天页进入时 `LaunchedEffect(Unit){ vm.refreshChats() }` 与 `LaunchedEffect(sessionId){ vm.newChat(...) }` 并发启动，两次交错时 `refreshChats` 的**旧快照**在 `newChat` 之后落地，把刚建的会话整个抹掉；`sendChat` 随即在 `chatSessions.value.find{it.id==sessionId}` 处拿不到会话而报错。库越大（会话/消息越多）读得越慢，窗口越容易命中。

**严重度**：低。文字仍留在输入框，用户可以重发或新建对话；但这是**用户正常操作被 App 拒绝**，且报错文案把"会话还在"说成"会话已不存在"。

**不是测试假象**：报错文案与触发点都在 App 自己的代码里；该错误只在 App 自己把会话从列表抹掉后才会出现，测试没有删除会话；同批另外 7 个用例通过，因为它们没踩到这个时间窗。

**最小失败证据**：`requirements/evidence/real-ai-e2e-20261021/failure-race-refreshchats.md`（含触发命令、屏幕原文、行号定位、机制说明）。

### 4.2 修复

只改 `app/src/main/java/cn/yanxu/study/ui/StudyViewModel.kt`（+23/-4 行）：

- 新增 `chatListMutex`，**只串行化会话列表的写入**，不包住库读取（读取仍然并行，不拖慢聊天页首屏）；
- `refreshChats` 刷新时**保留当前列表里这次没读到的会话**（并发新建的）；已经被删掉的会话不在当前列表里，不会被复活；
- `newChat` / `deleteChat` 的列表写入走同一把锁；
- 锁顺序统一为 `chatMutex` → `chatListMutex`，无死锁。

**未改动**：数据库 schema、工具注册表、15 类白名单数据范围、协议格式、签名与包名。

### 4.3 复验（2.0.14）

- 新增专项回归用例 G1 `theFirstMessageAfterOpeningTheAssistantIsNeverRejected`：打开助手后立刻输入并发送 → 会话仍在列表、首条消息被接受、助手回「查到 2 张概念卡」 → ✅ 通过。
- 整个 `SimulatedModelChatClosureTest` 在 2.0.14 上 **9/9 通过**（单跑该套件 25.562s；并入四个 AI 套件一起跑时合计 38 例、30.15s）。

### 4.4 修复后的整体结果（2.0.14 / code57）

| 检查 | 结果 |
|---|---|
| 设备套件 `AiLocalDataDeviceTest` | 13 例，0 失败 |
| 设备套件 `AiActionDeviceTest` | 8 例，0 失败 |
| 设备套件 `AiActionNewToolsTest` | 8 例，0 失败 |
| 设备套件 `SimulatedModelChatClosureTest` | 9 例，0 失败 |
| **设备合计** | **38 例，0 失败，0 跳过（30.15s）** |
| 单元测试（release 变体） | **77 类 / 557 例 / 0 失败** |
| `lintVitalRelease` | 通过（`assembleRelease` 内） |
| `aapt` badging / `apksigner` / `zipalign` | 全部通过，证书与批次一相同 |
| 升级后设备 `base.apk` 哈希 | `bcb798d1…7916cf`，与 `dist/YanXu.apk` 一致 |

**未跑的遗留门禁**：`tools/package_validation.py`（1.6.0 时代遗留，要求 `dist/validation/<version>/verified-release.sha256`、device-tests、Visual170DeviceTest、upgrade/reboot seed、baseline-1.6.0.apk 证书比对等）**本轮未重跑**。改用四项独立核验（aapt / apksigner / zipalign / 已装 `base.apk` 身份），并在 `dist/manifest.json` 里以 `packageValidation: false` 如实标注。

---

## 5. 图片链路：单独结论

**结论：服务端支持、App 侧装配链已在设备上实跑通过；真实多模态识别未验收。**

| 环节 | 结论 | 依据 |
|---|---|---|
| 服务方是否支持图片 | **支持** | 官方 `GET /models` 对 `deepseek-flash` 返回 `input_modalities: ["text","image"]`；[Vision 指南](https://api-docs.deepseek.com/guides/vision) 明确 JPEG/PNG/GIF/WebP、user 消息限定 |
| App 是否能带图 | **能** | 聊天页有"添加图片（可多选，最多 6 张）"；`AiChatScreen` 用 `PickMultipleVisualMedia`；另有错题原题图/作答/订正、课表截图、教材目录、分题、资料 OCR 等专用入口 |
| App 侧装配链 | **已在设备上实跑通过** | 用例 `aSyntheticImageIsAssembledIntoTheRealRequestBody`：写入一张 16×16 合成 PNG 到 App 自己的附件目录 → 作为会话草稿附件 → 真实发送 → 替身收到的请求体里出现 `data:image/png;base64,`，请求体 5744 B，图片挂在 `user` 消息上，**请求体不含本机文件路径** |
| 真实图片上传与识别结果 | **未验收** | 需要真实凭据 + 付费调用；本轮两者都没有 |

**不能由此推出的结论**：不能说"拍照错题 / AI 课表 / PDF OCR 通过"。这些链路在真实服务上的表现本轮**完全未验证**。也不存在"静默丢图后凭文本猜答案"的风险——本轮没有任何一次真实调用。

**后续方案（不需要本轮做）**：用户在 App 设置里填一次密钥后，先用 `GET /models` 做零费用连接测试，再拿一张无私人信息的合成图片走一次真实上传；服务端如返回不支持，应按官方限制调整 `AiWire` 的格式/大小上限，而不是另造 OCR 方案或切换第三方服务。

---

## 6. 代码走查发现的疑点（**未在运行时确认**，不计入本轮通过/失败）

以下 10 条来自对 `AiActionRepository.kt` / `AiLocalData.kt` / `AiActions.kt` 的逐条走查，**没有**在本轮设备上复现，因此**既不记为产品缺陷，也不记为已验收**。它们与本轮 A/B/C 的 15 类白名单数据、40 项工具无关，属于既有工具的细节：

| # | 疑点 | 位置 |
|---|---|---|
| 1 | `prefs.update` 传与现值相同的参数时，领域数据没变，却仍返回成功并追加一条"修改"审计条目 | `AiActionRepository.kt:1022-1036` |
| 2 | `reminders.update` 允许空参数，四个参数全空时什么都没改却返回成功且 `undoable=true` | `AiActionRepository.kt:1042-1056` |
| 3 | `review.basket` 注册表允许 `day` 参数，但实现只读 `wrongId` 与 `add`，`day` 被静默忽略 | `AiActionRepository.kt:779-782` |
| 4 | `review.basket` 移除一个本来不在篮子里的错题，写入相同内容却回报"已移除，剩 N 题" | `AiActionRepository.kt:784-789` |
| 5 | `undo.last` 筛选时没排除 `truncated` 记录，可能挑中一条实际不可撤回的记录并整条失败，不会回退到更早的可撤回记录 | `AiActionRepository.kt:1070-1077` + `:1146` |
| 6 | `timer.pause` 在没有计时任务时返回"成功" | `AiActionRepository.kt:1127` |
| 7 | 非确认类工具（`tasks.update` / `notes.update` / `tasknotes.update`）没有预览指纹保护，存在 lost update 窗口 | `AiActions.kt:71,74,87` + `AiActionRepository.kt:832-835` |
| 8 | `notes.update` 不检查重名，可改出两张同名概念卡（`notes.create` 反而有重名拦截） | `AiActionRepository.kt:668` vs `:679-697` |
| 9 | `notes.update` 传 `nodeId:""` 会把知识点关联清空，与"空 title 被忽略"的行为不一致 | `AiActionRepository.kt:683` |
| 10 | `data.delete` 撤回时写回的是**规范化后**的整行（`subject`/`errorType` 被覆盖为 `all`），与原始行可能不完全一致 | `AiLocalData.kt:151` + `:238-247` |

第 1、2、4 条与"不能报假成功"直接相关，建议在下一轮用**窄范围**设备用例定点复现；本轮不扩范围、不改产品代码。

---

## 7. 阻塞与未验收项（原样保留）

### 7.1 唯一阻塞项（可操作）

**真实 DeepSeek 端到端需要一份属于本项目的有效密钥。** 阻塞原因不是代码、不是网络、不是模型能力，是"没有可用于认证的凭据"。

要解开，只需要一步（**不需要把 Key 交给任何 AI、任何文档或 Git**）：

1. 在**用户自己的手机**上打开研序 → `我的` → `AI 与 DeepSeek` → `配置密钥` → 粘贴 DeepSeek API Key → `保存到本机`；
2. 密钥会用 Android Keystore 的 AES/GCM 加密保存在本机 `ai-local-secrets`（不进学习备份 ZIP，不进源码，不进 Git）；
3. 然后点 `测试连接`（**只打 `GET /models`，不产生生成费用**），确认界面从「认证：未验证」变成「认证：测试通过」；
4. 再在聊天里提一个真问题，才会产生计费请求。

做完第 1–3 步后，**A/B/C 三个场景可以直接在用户手机上按本报告第 3 节的步骤人工复核**；`data.*` 工具、白名单、预览、撤回的 App 侧行为本轮已在设备上证明是通的，剩下要验的只是"真实模型会不会自己产生这些工具调用"。

### 7.2 本轮未验收项（原样保留，不因"给了 Key"就全部解决）

| 项 | 缺什么 | 说明 |
|---|---|---|
| 真实 DeepSeek 文本端到端 | 有效凭据 | 见 7.1 |
| 真实图片理解 / 拍照错题 / AI 课表 / PDF OCR | 有效凭据 + 计费授权 | 服务端支持、App 侧装配已实跑；真实识别结果未验 |
| 真实模型自主产生**正确**工具调用 | 有效凭据 | 替身只能证明"给了正确工具块时 App 执行正确"，不能证明模型会自己给对 |
| 40 项工具 / 15 类白名单数据逐项端到端 | 有效凭据 + 逐项设计 | 本轮只覆盖 `notes.query` / `notes.update` / `data.update` / `data.delete` 四类代表；**不扩写成全部通过** |
| 英语完整范围（词表 / 真题篇目） | 真实内容 | 写入端已通，缺内容本身 |
| 实际学习速度、七天观察 | 真实使用**经过的时间** | 不模拟经过时间充数 |
| 真机（OPPO / Android 16）、TalkBack | 真实设备 | 本轮用受控模拟器，不据此外推 |
| 性能 p50/p95 | 真实测量 | 本轮无性能测量；前轮 14ms 是单次前台重排，不是分位数 |
| 完整应用回归 / 种子化历史升级链 | 全量测试时间 | 本轮只跑 AI 定向套件与 release 单元套件 |
| 真实学习完成速度与效果 | 真实时间 + 真实数据 | — |

**本轮不重新评分**：没有完整评分依据就不打分。

---

## 8. 证据索引

- 设备原始落盘：`/sdcard/Android/data/cn.yanxu.study/files/simchat-*.json` 与 `simchat-*-tree.txt`（语义树文本），按 `.gitignore` 留在本机与设备上。
- 入库的精简脱敏索引：`requirements/evidence/real-ai-e2e-20261021/evidence-index.json`。
- 失败证据：`requirements/evidence/real-ai-e2e-20261021/failure-race-refreshchats.md`。
- 产物核验：`dist/validation/2.0.14/`（`verified-release.sha256`、`apk-sha256.txt`、`apk-badging.txt`、`signature.txt`、`alignment.txt`、`device-tests.txt`）。
- 索引里只放：包与设备身份、每条操作记录的**短 id 前 8 位**、工具名、状态、前后值摘要、断言结论。**不含**密钥、认证头、完整请求体、本机绝对路径。

---

## 9. 本轮实际跑过的检查 / 未跑的

**跑过（都没有跳过）**：

1. `:app:assembleRelease :app:assembleReleaseAndroidTest -PyanxuTestBuildType=release -Pyanxu.buildRoot=F:\yanxu-build\accept-20261021`（独立构建输出目录，避开并行进程对共享输出目录的文件锁；源码仍在 `F:\学习app`，未复制项目）。
2. `:app:testReleaseUnitTest`（release 变体，77 类 / 557 例 / 0 失败）。
3. `apksigner verify --print-certs`（新测试 APK 与新正式包证书均为 `aeed2376…`）。
4. `adb install -r`（测试 APK）+ `adb install -r`（正式包从 2.0.13 升级到 2.0.14，无卸载、无 `pm clear`）；各批前后设备 `base.apk` 哈希均已记录。
5. 设备套件：批次一 `SimulatedModelChatClosureTest` 8 例（1 失败）；批次二四个 AI 套件合计 38 例（0 失败 / 0 跳过）。
6. 设备侧只读预检：`uiautomator dump` 读「我的 → AI 与 DeepSeek」界面原文；`shared_prefs` 目录清单（只看文件名）；`getprop` 读 AVD 身份；`nc` 测 `api.deepseek.com:443`。
7. 官方文档核对：模型列表、图像理解、格式与大小限制、计费口径。
8. `aapt dump badging` / `zipalign -c -P 16 -v 4` / 设备端 `sha256sum` 与 `dist` 产物三方对齐。

**未跑 / 未验收**：真实 DeepSeek 任何一次调用（无凭据、无付费授权）、真实图片上传与识别、全部 40 项工具逐项端到端、15 类数据逐类端到端、真机、TalkBack、性能 p50/p95、七天观察、英语完整范围、全量应用回归、种子化历史升级链、遗留 `tools/package_validation.py` 全门禁。

**本轮改了 App 源码**：`ui/StudyViewModel.kt`（会话列表竞态修复），版本升到 **2.0.14 / versionCode 57**，`dist/YanXu.apk` 与 `dist/YanXu-debug.apk` 已替换为 2.0.14，`dist/manifest.json` 已重写为真实值（`sourceCommit=bdb864e9d0cd831a30b90e793d2737baf63f4b95`，`previousRelease` 指向 2.0.13）。
