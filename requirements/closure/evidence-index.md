# 收口证据索引（S01–S07）

日期：2026-10-20。分支 `codex/app-closure-2.0.8-s0107`。配套 [`remaining-app-closure-2.0.8.md`](remaining-app-closure-2.0.8.md)。

用途：让主线在 2.0.8 / code51 上**只补真正需要的**，不复跑整套；并把“源码推断 / 仓储实测 / 本地替身 / 真实服务 / 实际手机”五类严格分开。

---

## 0. 本轮证据类型记账模板

| 类别 | 说明 | 记账列 |
|---|---|---|
| 源码推断（历史） | 仅 2.0.8 冻结源码只读核对 | `source_only` |
| 仓储 / JVM 单测 | 纯逻辑、解析、边界 | `repo_jvm` |
| 设备合成实测（release） | release 设备用例 | `device_release` |
| 真实服务 | 真实 DeepSeek 等 | `real_service` |
| 实际手机 | 用户授权的真机连续使用 | `real_phone` |

原则：**上一列不能替代下一列**。

---

## 1. 本轮目标包身份（沿用 2.0.8 / code51）

| 项 | 值 | 来源 |
|---|---|---|
| 版本 / code | **2.0.8 / 51** | `app/build.gradle.kts`、`dist/manifest.json` |
| 字节 | 18,968,681 | `dist/manifest.json` |
| SHA-256 | `e162a04c23e62e18b2316cbd6908ff89e8a26910616047dc64805184163ca0b4` | `dist/manifest.json` |
| 证书 SHA-256 | `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9` | `dist/manifest.json`（与 2.0.6/2.0.7 连续） |
| 包名 | `cn.yanxu.study` | `app/build.gradle.kts` |
| sourceCommit | `95883e0` | `acceptance-2.0.8-release-closure.md` §1 |
| 单元测试 | 67 类 / 474 例 / 0 失败 | `dist/manifest.json.tests.unit` |
| release 设备测试 | 38 例 / 0 失败 | `dist/manifest.json.tests.releaseDevice` |
| AI 真实调用 | `paidGenerationCalls: 0`、`realGenerationVerified: false` | `dist/manifest.json` |

**未改动**：本轮不动 `dist/`、不动 `app/build.gradle.kts`、不动 `data/`、`engine/`、`ui/`、`guard/`。

---

## 2. 现有证据按 S01–S06 分账

| S | 能力 | 现有证据 | 类别 | 备注 |
|---|---|---|---|---|
| S01 | 协议层 / 工具注册 | `AiProtocolTest.newDomainsAreRegisteredWithTheirRequiredFields`、release 设备 38 例 | `repo_jvm` + `device_release` | 替身；真实模型 0 次 |
| S01 | F10 多轮（替身） | `AiChatLoopDeviceTest 2` | `device_release` | 替身 |
| S02 | AiActionCard 直达任务 | `ui/AiActionCard.kt:72-77` | `source_only` | 笔记/错题/书签/课表/提醒/备份交接卡片点击行为未在 release 用例中断言 |
| S02 | `backup.prepare` 文本 | `data/AiActionRepository.kt:1008-1016`、`AiActionNewToolsTest.backupPrepareIsAHandoffWithoutWritingData` | `source_only` + `device_release` | summary 含“文件选择器”；跳转按钮行为未断言 |
| S03 | ZIP 主干 + 缺附件 + 损坏包 | `BackupRoundTripAiStateTest 1`、`BackupEdgeCasesTest 2` | `device_release` | 取消 / 恢复失败 / 系统选择器回退未实测 |
| S03 | 旧链覆盖升级（2.0.6→2.0.8） | `acceptance-2.0.8-release-closure.md` §4.1 | `device_release` | 旧链 2.0.6→2.0.7 / 2.0.4→2.0.6 未跑 |
| S04 | 真实 reboot 计时恢复 | `RebootTimerDeviceTest` | `device_release` | boot_count 3→4；通知 / 管控拦截 / 桌面小组件未实测 |
| S04 | 进入任务即计时 / 暂停 / 跨页 | `NavigationTest`、`StudyFlowDeviceTest 2` | `device_release` | 真实第三方 App 拦截未跑 |
| S05 | J2（卡住对话框） | 并行 B `daily-journey-findings.md` §设备实测状态（“未跑到”） | `source_only` | 本轮纳入待补 |
| S05 | J5（错题知识点筛选） | 并行 B 同上：引擎 `WrongFilter` 支持 `nodeIds`、考前篮子可节点；主面板未暴露 | `source_only` + 截图 | 本轮纳入待补 |
| S05 | C13/C24/C28/C60 等 | `AiActionNewToolsTest.paperResultBasketAndRemindersLandAndUndo` | `device_release` | 沿用 |
| S06 | 性能 / 可访问性 | 缺 | — | 全部“未跑” |
| S07 | 65 条矩阵 | `acceptance-matrix-2.0.8.md` | `device_release`（部分） | 本轮**不**修改矩阵 |

---

## 3. 待补最小实际路径（不冒充已跑）

每项标注：实际 UI / 仓储 / 替身 / 真实服务 / 实际手机 的目标类别。

### 3.1 S01 — 真实 DeepSeek 全链路（目标：真实服务）

| 目标用例 ID | 场景 | 目标证据 | 目标类别 |
|---|---|---|---|
| `S01-F10-real-1` | 一句话查→改→读回→撤回 | release 设备 + 真实 Key | `real_service` |
| `S01-F10-real-2` | 多候选澄清 | release 设备 + 真实 Key | `real_service` |
| `S01-F10-real-3` | 批量预览 | release 设备 + 真实 Key | `real_service` |
| `S01-F01-real-1` | 相册/拍照→识题→指出问题→分类 | release 设备 + 真实 Key（题图能力先核对） | `real_service` |
| `S01-F08-real-1` | 课表材料→提取→校正→预览→应用→撤回 | release 设备 + 真实 Key（提取能力先核对） | `real_service` |
| `S01-OCR-real-1` | OCR / 分题 / 目录 / 讲题 / 追问逐入口核对 | release 设备 + 真实 Key | `real_service` |
| `S01-CANCEL-real-1` | 中途取消 | release 设备 + 真实 Key | `real_service` |

**前置**：用户为本项目配置并授权有效凭据；不擅自创建/借用/付费。

### 3.2 S02 — 直达真实对象（目标：实际 UI）

| 目标用例 ID | 场景 | 目标证据 | 目标类别 |
|---|---|---|---|
| `S02-note-1` | 笔记改标题后卡片直达概念卡详情/列表 | release 设备 | `device_release` |
| `S02-wrong-1` | 错题分类后卡片直达错题详情 | release 设备 | `device_release` |
| `S02-bookmark-1` | 书签更新后卡片直达主线书签视图 | release 设备 | `device_release` |
| `S02-timetable-1` | 课表增改后卡片直达课表对应行 | release 设备 | `device_release` |
| `S02-reminder-1` | 提醒更新后卡片直达偏好设置 | release 设备 | `device_release` |
| `S02-backup-1` | `backup.prepare` 卡片显示“已准备，等待选择位置”，并提供真实跳转动作 | release 设备 | `device_release` |
| `S02-chat-1` | 多结果逐项可见；字号/横屏/键盘不溢出 | release 设备 + 截图 | `device_release` |
| `S02-network-fail-1` | 网络总结失败时仍能查看真实结果 | release 设备 | `device_release` |

### 3.3 S03 — 备份/资料/存储（目标：实际 UI）

| 目标用例 ID | 场景 | 目标证据 | 目标类别 |
|---|---|---|---|
| `S03-attachment-restore-1` | 多图聊天附件 / 合成照片 / PDF 导出→恢复→重开一致 | release 设备 | `device_release` |
| `S03-attachment-restore-2` | 原 PDF 页码、聊天附件引用指向真实页面 | release 设备 | `device_release` |
| `S03-selector-cancel-1` | `ACTION_CREATE_DOCUMENT` 取消，库不变 | release 设备 | `device_release` |
| `S03-restore-cancel-1` | 恢复预览点取消，原库不变 | release 设备 | `device_release` |
| `S03-restore-fail-1` | 恢复中失败（空间不足 / 中断 / 校验失败）→ 库不变 | release 设备 | `device_release` |
| `S03-safety-1` | 恢复前安全副本可独立预览/读回 | release 设备 | `device_release` |
| `S03-cache-1` | 清缓存只删可重建数据，不删原图/PDF/唯一备份/被引用附件 | release 设备 | `device_release` |
| `S03-pdf-1` | PDF 缩放/翻页/旋转，返回保持位置 | release 设备 | `device_release` |
| `S03-pdf-2` | OCR 搜索命中真实页；未 OCR 页如实不可搜 | release 设备 | `device_release` |
| `S03-import-fail-1` | 资料导入失败不导致任务进度改变 | release 设备 | `device_release` |

### 3.4 S04 — 计时 / 管控 / 通知 / 小组件（目标：实际 UI + 实际手机）

| 目标用例 ID | 场景 | 目标证据 | 目标类别 |
|---|---|---|---|
| `S04-guard-1` | 从正常任务入口触发管控，真实打开未放行 App 证明拦截 | 合成 AVD（需装第三方 App + 管控配置） | `device_release` |
| `S04-guard-2` | 约定放行 App、相机/文件选择可用 | 同上 | `device_release` |
| `S04-permission-1` | 无通知权限 / 后台限制 / 无障碍中断时界面与计时真实 | 合成 AVD | `device_release` |
| `S04-notif-1` | 学习/延期/休息提醒真实发送与点击定位，重复限制生效 | 合成 AVD | `device_release` |
| `S04-widget-1` | 桌面小组件实际放置、显示、隐私遮挡、点击定位任务 | 合成 AVD | `device_release` |
| `S04-widget-2` | 重复进入不重开计时 | 合成 AVD | `device_release` |

### 3.5 S05 — 已有功能最小闭环（目标：实际 UI）

| 目标用例 ID | 场景 | 目标证据 | 目标类别 |
|---|---|---|---|
| `S05-j2-1` | 卡住对话框“材料找不到”到既有材料入口 ≤2 次点击 | release 设备 | `device_release` |
| `S05-j2-2` | 纸书无内置副本时显示具体书册章节与可执行指引 | release 设备 | `device_release` |
| `S05-j5-1` | 错题本主筛选面板暴露 `nodeIds` 维度 | release 设备 | `device_release` |
| `S05-j5-2` | 保存筛选/随机复习遵守同一范围；空结果不跨范围补题 | release 设备 | `device_release` |
| `S05-wrong-1` | 已会退出 / 复错恢复；不擅自另定连续次数 | release 设备 | `device_release` |
| `S05-paper-1` | 纸书结果修改撤回；完成/书签重复保存幂等 | release 设备 | `device_release` |
| `S05-note-1` | 任务笔记/草稿快速返回 / 清空 / 切后台 / 保存失败重试 | release 设备 | `device_release` |
| `S05-search-1` | 搜索定位原记录；PDF 内容与题答分离 | release 设备 | `device_release` |

### 3.6 S06 — 性能 / 可访问性（目标：30 次采样）

| 目标用例 ID | 场景 | 目标证据 | 目标类别 |
|---|---|---|---|
| `S06-perf-1` | 主要操作 30 次点击反馈 ≈200ms | 合成 AVD + release | `device_release` |
| `S06-perf-2` | 1000 条相关记录保存/搜索 p95 ≤1 秒 | 合成 AVD + release | `device_release` |
| `S06-perf-3` | 冷启动 ≤5 秒（区分进程冷启动 / 首次初始化 / 大数据） | 合成 AVD + release | `device_release` |
| `S06-perf-4` | 长聊天 / 千级记录 / 多图 / 大图 / PDF / 连续进退 / 旋转 / 低空间 / 断网恢复 | 合成 AVD + release | `device_release` |
| `S06-a11y-1` | 正常 / 1.3× / 2× 字号、横屏、键盘、长结果卡 | `device_release` + 截图 | `device_release` |
| `S06-a11y-2` | TalkBack 关键控件名称 / 焦点 / 选择状态 / 错误反馈 | `device_release` | `device_release` |

---

## 4. 与并行 B 的去重表（避免证据冲突）

| B 的结论 | 本轮处理 | 备注 |
|---|---|---|
| H-1（卡住对话框材料入口断链） | 纳入 S05 `S05-j2-1` | 同包同状态再核；不复制执行 |
| H-2（已排超过当日可用空档） | 归上一条课表任务 | 不在本轮；引用其结果 |
| H-3（窗口收窄后旧排位未对账） | 归上一条课表任务 | 不在本轮；引用其结果 |
| N6（错题本知识点筛选） | 纳入 S05 `S05-j5-1` | 沿用 B 的“引擎能力在，主面板未暴露”定性 |
| N4（nextExercise 倒减） | 不重做；B 已撤回 | 文案按 B 的更正 |
| N7（用户 180 分钟配置） | 不列程序故障 | 沿用 B 的 C5 |
| E-02（签名字段口径） | 不列扣分 | B 已撤；文档同时写配置名/别名/指纹/v1v2v3 |
| 2.0.7 历史 5.0 分 | 不继承 | 仅对 2.0.6 成立 |
| 2.0.7 “证据不足不评分” | 不冒充 | 本轮同样“证据不足，不评分” |
| 1.7.4 历史样本 | 仅结构对照 | 不作 2.0.8 故障证据 |

---

## 5. 65 条矩阵对接规则

- 本轮**不**修改 `requirements/acceptance-matrix-2.0.8.md`。
- 新增/补验条目以“待主线补验”形式汇总于 `remaining-app-closure-2.0.8.md` §8.3；执行时由主线在合流包按 release 设备实测结果合并。
- 同一能力被 A/B/本轮多线覆盖时，按 release 设备用例为最终依据；JVM 替身仅在无 release 证据时引用。
- “未执行本轮 50 项”维持原状；新增“部分/通过”必须附 release 设备用例 ID。

---

## 6. 未入库

- 真实课表原始导出、课名、上课时间、姓名、院校、任何 Key、APK、`_review/` 全部取证物（`.gitignore` 覆盖）。
- 用户手机数据库 / 学习进度 ZIP（仅 App 内导出，不上传）。
- 真实测试凭据（任何 Key、Token、签名私钥）。

---

## 7. 本轮不宣告

- ✗ “真实 AI 通过”——0 次付费调用，外部阻塞。
- ✗ “达到 8.5 可停止”——证据不足。
- ✗ “F10 全域已闭环”——只对替身闭环，真实模型阻塞。
- ✗ “管控已生效”——尚未真实拦截第三方 App。
- ✗ “备份边界已覆盖”——只覆盖主干 + 缺附件 + 损坏包。
- ✗ “性能已达标”——尚未采集。
- ✗ “TalkBack 已适配”——尚未实测。
- ✗ “桌面小组件已闭环”——尚未实测真实放置/刷新/点击。
- ✗ “一周观察完成”——未开始。
- ✗ “题稿 215 项缺稿已补”——内容依赖，独立题目线负责。

本轮**只**宣告：

- ✓ 本索引与 `remaining-app-closure-2.0.8.md` 已撰写并按本轮 commit 规则入仓。
- ✓ 现有证据按五类分账（S01–S06）。
- ✓ 待补最小实际路径已列出（不冒充已跑）。
- ✓ 与并行 B 的去重与边界已写清。