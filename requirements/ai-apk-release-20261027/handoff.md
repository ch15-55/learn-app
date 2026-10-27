# 2.0.31 / versionCode 74 本地正式 APK

2026-10-27；用户本轮要求检查并完善「研序」App 的 AI 助手图片可靠性，完成修改、测试和交付。分支 `task/ai-image-reliability-20261027`。已更新本地正式安装包与发行清单；未创建 GitHub Release/Tag，未合 main。

本包是「AI 图片与操作可靠性」那一轮代码的正式发布。功能改动、边界与未验证项见 [AI 图片轮交接](ai-image-reliability-20261027/handoff.md)；本文件只记录发行身份、证据与门禁。

## APK 身份与输入

- `dist/YanXu.apk` 与 `dist/YanXu-debug.apk` 为同字节 Release：**2.0.31 / code74**，**20,776,274 字节**。
- SHA-256：`bf11e8fc8298565489c3787f62b3b15bb81ca807ce73258c2650820d3f89c8b3`（与 `dist/validation/2.0.31/verified-release.sha256` 逐字一致）。
- package `cn.yanxu.study`，minSdk26、targetSdk36，无 application-debuggable；v2/v3 签名有效。
- 证书 SHA-256：`aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`，与上一正式包 2.0.30 相同，未更换签名密钥，覆盖安装可保留学习数据。
- 产品构建来源 **`c5f58a4c22a42a18dd47de403c54de8a4568b9f7`**。release 输入 **220/220 文件、差异 0**，指纹 `1160c05c7cdc9b1f66ef979b239dec3a755a30e4a475c8a359c0a3c451fdc8e4`；unit 104 文件、device 117 文件同源；构建时产品文件脏改动 0。
- 原目录构建，正常 `app/build/` 输出，无副本/worktree、无仓库外 APK 副本。APK 未上传 Git。

## 本轮实跑

| 检查 | 结果 | 证据 |
| --- | --- | --- |
| JVM 单元 | **102/102 类、796/796 例**，失败/错误/跳过 0 | `dist/validation/2.0.31/TEST-*.xml`（按 XML 复算：102 份、796 例、0/0/0） |
| lint | **0 错误、38 警告、2 提示** | `dist/validation/2.0.31/lint.txt` |
| 设备套件 | **2/2 份、35/35 例**，同一 release APK | `device-ai.txt`（34 例）、`device-upgrade.txt`（1 例） |
| 覆盖升级 | **7/7 项学习数据读回** + 1/1 例装机状态读回 | `upgrade.json`、`device-upgrade.txt` |
| 包身份 | package/versionCode/minSdk/targetSdk/非 debuggable 实测一致 | `badging.txt` |
| 签名 | v2/v3 有效，证书摘要与旧包一致 | `signature.txt` |
| zipalign | Verification successful | `alignment.txt` |
| 发行门禁 | `tools/package_validation.py --check-only`：**ok=true、problems=0**（该脚本 check-only 按原约定退出码为 2） | 门禁输出 |
| 仓库卫生 | `tools/check_repository_hygiene.py --verify-apk` 通过，实包摘要与清单一致 | 卫生检查输出 |

设备为 API33 合成模拟器 `yanxu-ai-release-20261027`，**不是实机**。设备证据使用合成图片与假传输，不冒充真实模型调用。装机 base.apk 摘要与候选包摘要一致（`device-ai.json`、`device-upgrade.json`）。

## 覆盖升级

正式 **2.0.30 / 73** → 本包，`adb install -r`，升级段不卸载、不清库。firstInstallTime 前后均为 `2026-10-27 09:40:00`；装机 base.apk 与本包摘要一致。

逐身份读回：任务、笔记草稿、书签、小测绑定、试卷草稿、小测成绩，并含「缺草稿必须被拒绝」反例，**7/7 项通过**；另有 1 例装机可识别状态读回通过。

## 失败与边界

- 设备界面用例在本轮早中期曾失败（窄屏大字号下卡片按钮横向溢出、滚动助手在低密度小屏上跨过目标、输入区被固定区挤没），修正产品布局与测试定位方式后在**同一 release APK** 上复跑全绿；失败过程保留在 AI 图片轮的 `build/ai-image-reliability-20261027/`，不写成通过。
- **真实服务未验证**：没有获授权的真实 DeepSeek 密钥与费用预算，本轮未发生真实生成请求，账单未读取（费用未知，不写 0 元）。图片真实理解准确率、真实图片选择器人工流程未验证。
- **真机未验证**；Android16 运行时、TalkBack、七天观察、性能 p50/p95、覆盖升级 A/B/C 各 3 次均未跑。
- 未改题库、小测、题量与已有私人学习记录；未改包名、签名与学习数据结构。
- 本轮只升这一次版本号，未重复升版。

## 交接

VERSIONING 保留当前与最近两版详情；更早记录留在 `requirements/history/`。开工已有的 `requirements/evidence/intensive-20261021/audit-table.*` 改动与未跟踪的其它线目录一律不动、未提交。

只提交本批明确路径与公开发行证据，不上传 APK、缓存、私人档案、密钥或助手状态。按 GIT_WORKFLOW 推任务分支并核远端 SHA；回执区分本地正式 APK、Git 源码备份与已发布状态。无在飞 Agent。
