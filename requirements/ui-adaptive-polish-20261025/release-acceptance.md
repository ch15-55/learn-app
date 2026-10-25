# 2.0.29 发行前验收结论（2026-10-25）

对象：2.0.29 / versionCode 72，分支 `task/ui-adaptive-polish-20261025`。用户明确回复“更新”，授权把已测试候选更新为正式 APK 并合入 main；真机未验作为知悉并接受的已知风险，不写成已验证。未创建 GitHub Release 或 Tag。

## 1. 冻结包与来源

- 正式包：`dist/YanXu.apk`；兼容别名：`dist/YanXu-debug.apk`。两者均为 20,759,894 字节。
- SHA-256：`0460e7bf58018a7002b09d134b5c1410a05bdff5ca92498dc6d21d25691f4bf4`，与冻结候选、构建输出及覆盖升级后的装机 base.apk 一致。
- 产品来源：`a7ce95f37694dc2747f4901aab1141309bcfb6a6`。`release_input_hash.py --verify-commit a7ce95f3`：checked 220、mismatchCount 0。后续 androidTest 与文档提交不作为产品构建来源。
- aapt/package_validation 实测：`cn.yanxu.study`、2.0.29/72、minSdk26、targetSdk36、release 不可调试。
- apksigner 实测：v2/v3 有效；证书 SHA-256 `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`，与旧正式包一致；未生成或替换密钥。zipalign 检查由门禁执行通过。

## 2. 全量 JVM 与 lint

发行轮实际执行 `:app:cleanTestDebugUnitTest :app:testDebugUnitTest`，JDK 17、offline，`BUILD SUCCESSFUL in 27s`。独立复算工具先通过自测 3/3（1 正例、2 反例），再读取本轮磁盘 XML：

| 项 | 已读 | 期望 | 遗漏 |
|---|---:|---:|---:|
| JUnit XML / 测试类 | 101 | 101 | 0 |
| 用例 | 758 | 758 | 0 |
| 编译产物中含 `@Test` 的类 | 101 | 101 | 0 |
| XML 内部不一致 | 0 | 0 | 0 |

失败 0、错误 0、跳过 0。758 是本批实测数，比 2.0.28 的 757 多 1 例，不沿抄旧版。lint 按 XML severity 复算：0 错误、36 警告、2 提示。

## 3. 候选设备与截图证据

设备均为 API33 模拟器 `emulator-5782`（AVD `yanxu-center-final-20261022`），不是真机。

- 候选包设备证据 **6 份/6 例**：UI 采集、导航/菜单/重建与草稿、计划详情与滚动状态、导出与学习数据、真实 IME、覆盖升级读回各 1 例。正式 2.0.28 上的播种不计入本包设备用例数。
- 改前正式 2.0.28 与改后 2.0.29 截图各 **64/64**，64 对同名同尺寸，2/2 合成夹具字节一致；前后各 16 张联系表均逐张复核。
- 覆盖正常/1.6 倍字号、浅色/深色、竖屏/横屏、空态、全部完成、长标题、计时、菜单与真实键盘。原始证据在 `build/ui-adaptive-polish-20261025/`，精简公开证据在 `dist/validation/2.0.29/`。

## 4. 覆盖升级

路径：正式 2.0.28/code71（`fedec4b1…`）→ 2.0.29/code72（`0460e7bf…`），`adb install -r`，不卸载、不清库、不清应用数据。

- firstInstallTime 前后均为 `2026-10-25 09:52:06`，未变。
- 装机 base.apk 摘要与候选包逐字一致。
- 任务、笔记草稿、书签、小测绑定、试卷草稿、小测成绩 6 类逐项一致；含 1 个“缺笔记草稿必须被拒绝”的故意反例。
- 冷启动 → 今日 → 计划 → 任务详情 → 返回 → 重进均可达；桌面卡片冷启动无 `Navigation graph has not been set`、无 `FATAL EXCEPTION`。
- 最终计数 **13/13、遗漏 0**。升级脚本自测正例 6/6、反例 12/12。

发行脚本先后遇到 PowerShell 作用域、adb stderr 被当异常、transient UI dump 空结果三类工具问题；前两次未形成完整验收，第三次以新案例 `r229rel3` 从头完整重跑才得到上述结果。失败日志保留，未计为通过。

## 5. 发行门禁与清单

`tools/package_validation.py --check-only`：**ok=true、problems=0**。门禁读取同一候选包并核对包身份、签名、zipalign、装机凭据、JVM 758 例、lint、6 份设备证据、覆盖升级与 release 输入指纹。

随后由同一门禁更新 dist；`finalize_manifest_229.py` 仅校正本轮叙述口径，自测正例 1/1、反例 11/11，并复核版本、摘要、758/6/13 等关键计数。发行清单保留历史版本，上一正式包登记为 2.0.28/code71。

## 6. 未验与结论

**真机、Android 16、TalkBack、真实 AI、七天观察、同档案性能测量、覆盖升级 A/B/C 三路径均未执行。** 模拟器结果不外推真机，不报性能分位；真实写入的更多学习场景不因本轮 UI 验证而扩大宣称。

结论：2.0.29 已作为本地正式 APK 交付，dist 与发行清单已更新，发行门禁通过；按用户授权合入 main 并推送。真机未验仍是明确保留的发布风险。
