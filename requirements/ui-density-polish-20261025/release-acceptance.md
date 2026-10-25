# 2.0.28 候选发布前验收结论（2026-10-25）

对象：2.0.28 / versionCode 71，分支 `task/ui-density-polish-20261025`。
候选包：`build/ui-density-polish-20261025/app/outputs/apk/release/app-release.apk`，
20,759,890 字节，SHA-256 `fedec4b17a29ccb75d71924bd5819a9105d0a23bba3ec6c31e6e6706f7f5fbdb`（本轮开工按磁盘复核一致，收口后再次复核未变）。
正式版 2.0.26 已被本版取代；dist 与发行清单已更新为 2.0.28。

本轮**未改任何产品代码**（只新增了两份 androidTest），因此没有重建包、没有新的包摘要、没有产品缺陷修复。

## 0. 最终决定（用户明确授权）

用户明确决定：**没有真机，不再等待真机验收，直接将现有 2.0.28 候选更新为正式 APK**，并授权合入 main、推送 main。

- 真机未验作为**用户知悉并接受的已知风险**记录，不再作为阻止本次发布的理由。
- 约束：模拟器结果**不得**写成真机验证；本文件与发行清单里的设备结论一律标注为 API33 模拟器。
- 不创建 GitHub Release 或 Tag；不扩展到其他功能开发。

## 1. 已有模拟器验证（交付轮，本轮未复跑）

| 项 | 覆盖数 |
|---|---|
| 改前截图采集 | 36/36，1/1 用例（来源是**真实 2.0.27 基线包**，装在 API33 模拟器上，**不是真机**） |
| 改后截图采集 | 36/36，3/3 用例（采集 + 计划进入详情 + 导出） |
| 自然进程死亡恢复 | 4/4，旧 PID 24568 → 新 PID 24874 |

## 2. 本轮全量 JVM 结果（实跑，按本轮 XML 复算）

| 项 | 已读 | 期望 | 遗漏 |
|---|---|---|---|
| JUnit XML 文件 | 101 | 101 | 0 |
| 测试类 | 101 | 101 | 0 |
| 用例 | 757 | 757 | 0 |
| 失败 / 错误 / 跳过 | 0 / 0 / 0 | — | — |
| 编译产物中含 `@Test` 的类 | 101 | 101 | 0 |

- 构建：`BUILD SUCCESSFUL in 3m 47s`，JDK 17.0.20.101-hotspot，offline，buildRoot/project-cache 均在本批 build 内。
- 复算：`build/ui-density-polish-20261025/recount_full_jvm.py` → `jvm-full-recount.json`；工具自测 3/3（1 正例 + 2 反例）。
- 交叉核对一：101 个 XML 的属性与元素逐个吻合，内部不一致 **0**。
- 交叉核对二：编译产物 101 个含 `@Test` 的类全部有 XML，遗漏 **0**。
- 源码对照：`app/src/test` 103 个 `.kt`，其中 `ExamFocusTestSupport.kt`、`FoundationUnitClassification.kt` 不含 `@Test`，其余 101 与 XML 一一对应。
- **757 例是本轮 XML 的数字**，未沿用上一轮 754 例。
- lint（产品代码未改、沿用同包报告，按磁盘现文复算）：错误 0、警告 36、提示 2。

## 3. 发布前冻结核验（本轮实跑）

| 项 | 结果 |
|---|---|
| 大小 / SHA-256 | 20,759,890 字节 / `fedec4b1…`，与记录一致 |
| aapt2 包身份 | package `cn.yanxu.study`、versionName `2.0.28`、versionCode `71`、minSdk 26、targetSdk 36 |
| debuggable | manifest 中无 `android:debuggable` 属性 → false（与 2.0.26 同一约定） |
| apksigner | Verifies；v2 = true、v3 = true、v1/v3.1/v4 = false |
| 证书 SHA-256 | `aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`，**与正式 2.0.26 逐字一致**；未生成、替换或上传签名密钥 |
| 来源提交 | `release_input_hash.py --verify-commit 3236d0c…`：checked 220、mismatchCount **0**（release 输入与提交态一致） |

## 4. 本轮设备实际覆盖路径（API33 模拟器，**不是真机**）

设备：emulator-5590，AVD `yanxu-startup-write-fix-20261024`，Android 13 / API 33，本线独占。
路径：正式 2.0.26（`8a3340d5…`）→ 候选 2.0.28（`fedec4b1…`），`adb install -r`，**不卸载、不清库、不清应用数据**。

| 项 | 结果 |
|---|---|
| 播种（跑在正式 2.0.26 上，不清库） | 1/1 |
| 覆盖安装后读回（跑在候选包上） | 1/1，含 1 个"缺笔记草稿必须被拒绝"的反例 |
| firstInstallTime | 升级前后均为 `2026-10-25 10:23:13`，**未变** |
| 装机 base.apk SHA-256 | `fedec4b1…`，与候选包**逐字一致** |
| 保留项 | 任务、笔记草稿、书签、小测绑定、试卷草稿、小测成绩（6 类逐项一致） |
| 只读与导航冒烟 | 冷启动 → 今日 → 计划 → 任务详情 → 返回 → 重进，全部可达 |
| 桌面卡片冷启动入口 | logcat 无 `Navigation graph has not been set`、无 FATAL EXCEPTION |
| 计数 | read 13 / expected 13 / missing 0 |

脚本 `build/ui-density-polish-20261025/verify-release-upgrade.ps1` 自测 positive 6/6、negative 11/11。

**过程中发现并纠正的一次自己的错误**：发行收口把 `dist/YanXu.apk` 换成了候选包，脚本再拿它当"基线"就退化成同版本重装。已改为使用独立冻结的 2.0.26 包，并在脚本里加"基线与候选必须是两个不同的包"的硬闸门与反例，随后重跑得到上表的真实跨版本结果。

## 5. 发行门禁

`tools/package_validation.py --check-only`：**ok = true、problems = 0**（该工具 `--check-only` 固定返回退出码 2，以 `ok` 字段为准）。
门禁独立复算：包身份、证书摘要、JVM 101 类/757 例/0 失败、lint 0 错误/36 警告、候选包上设备套件 2 份/4 例、覆盖升级 2.0.26→2.0.28 的两端摘要与 firstInstallTime、release 输入指纹。

发行清单由 `tools/finalize_release.py` 按磁盘现文重算生成，再由 `build/ui-density-polish-20261025/finalize_manifest_228.py` 做**轮次口径修正**（该脚本自测 positive 1/1、negative 12/12）：
把通用收口工具里按"接入题库单元"那一类批次写死的叙述字段改成本轮事实——`questionAssetsChanged` 改为 false、覆盖升级口径改为本轮的模拟器单路径、去掉 2.0.26 的性能数字并标明历史来源、登记用户授权的真机风险。

## 6. 未执行 / 未验项

- **真机**：安装、备份、`install -r` 覆盖、签名与包名核对、启动与恢复、今日/计划/详情冒烟、桌面卡片入口、小测展示 —— 全部未执行。这是用户明确接受的已知风险。
- Android 16、TalkBack、真实模型调用、七天观察 —— 未执行。
- 「真实提交与完成写入」「修改学习时长或排程」—— 未验证。
- 同档案性能测量、启动耗时 —— 本轮未做，2.0.26 的数字不代表本包。
- 覆盖升级 A/B/C 三路径各 3 次 —— 本轮未做（2.0.26 的 9/9 属该版）。
- 横屏 + 1.6 倍字号下计划页首屏任务行需滚动才可见 —— **已知欠账，本批未改**，不冒充已修复。

## 7. 结论

**已按用户授权完成发布**：2.0.28 作为本地正式 APK 交付，发行清单与 dist 已更新，发行门禁 ok=true。
本次发布的已知风险是**真机未验**；其余自动化证据（101 类/757 例、lint 0 错误、包身份、签名一致、模拟器覆盖升级 13/13）均已由外部脚本按磁盘现文复算。
