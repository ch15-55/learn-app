# 2.0.28 候选 真机验收记录（2026-10-25）

本文件记录 2.0.28 / versionCode 71 候选的**真机**验收执行情况。结论先行：

> **真机部分本轮未执行。** 验收开始时没有可用的真实 Android 设备，按验收规程在"确认真机连接"这一步停止，
> 没有用模拟器替代，也没有把既有模拟器结果当作真机结果上报。
>
> **后续（2026-10-25 发行轮）：用户在知悉这一点后明确授权发布 2.0.28**，真机未验作为**用户接受的已知风险**
> 登记在 `dist/manifest.json` 的 `userAcceptedRisk` 与 [release-acceptance.md](release-acceptance.md) §0。
> 模拟器上完成的覆盖升级**只写成"API33 模拟器覆盖升级通过"**，不写成真机通过。

## 1. 设备识别结果

### 1.1 adb 设备列表

```
$ adb devices -l
List of devices attached
emulator-5590          device product:sdk_gphone64_x86_64 model:sdk_gphone64_x86_64 device:emu64x transport_id:11
emulator-5592          device product:sdk_gphone64_x86_64 model:sdk_gphone64_x86_64 device:emu64x transport_id:10
emulator-5782          device product:sdk_gphone64_x86_64 model:sdk_gphone64_x86_64 device:emu64x transport_id:2
```

三个条目的 `device` 字段都是 `emu64x`、`model` 都是 `sdk_gphone64_x86_64`，**全部是 Android 模拟器**；
没有任何 `serial` 形态为真机序列号的条目（真机通常表现为 `<厂商序列号> device product:... model:...`）。
adb 版本 37.0.1（`F:\android-toolchain\sdk\platform-tools\adb.exe`）。

### 1.2 Windows 侧交叉核对

- `Get-PnpDevice -PresentOnly` 中与 Android 相关的只有蓝牙耳机（OPPO Enco Air5 Pro、HUAWEI FreeBuds 5i）与两个通用 `USB Composite Device`（VID_174F、VID_373B、VID_3554，均非手机厂商 VID）。
- 按常见安卓厂商 USB VID（VID_18D1 Google / 04E8 Samsung / 2717 Xiaomi / 2D95 vivo / 22D9 OnePlus / 0BB4 Vivo / 12D1 Huawei）检索 `Win32_PnPEntity`：**无任何匹配**。

两条独立证据一致：本机当前没有连接真实 Android 设备。

### 1.3 判定

| 项 | 结果 |
|---|---|
| 可用真机数量 | 0 |
| 判定依据 | adb 列表全部为 `emu64x` 模拟器；Windows PnP 无手机 VID |
| 处置 | 真机安装/备份/冒烟**整体停止**，不以模拟器替代 |

## 2. 本轮未执行的项（逐条列出）

以下每一条都是**未执行**，不是"通过"，也不是"模拟器上等价验证"：

| 编号 | 未执行内容 | 停止原因 | 关联风险 |
|---|---|---|---|
| D1 | 通过 App 原有导出功能生成完整 ZIP 备份，核对文件存在/大小/条目/可读性 | 无真机，无真实学习档案可导出 | 真实数据备份链路未在本候选上验证 |
| D2 | `adb install -r` 覆盖安装候选 APK | 无真机 | 候选包在真机上的安装路径未验证 |
| D3 | 安装前后 `firstInstallTime`、versionName/versionCode、装机 `base.apk` 摘要核对 | 无真机 | 覆盖安装不丢数据的判据未在真机复核 |
| D4 | 签名与包名一致性核对（`cn.yanxu.study`） | 无真机 | 候选包签名一致性仅由同包模拟器证据间接支撑 |
| D5 | 启动与恢复：冷启动无崩溃、无 "Navigation graph has not been set"；任务/记录/书签/笔记/草稿仍在；回 HOME 与系统回收后恢复 | 无真机 | `Root.kt` 桌面卡片导航修复只在模拟器上验证过 |
| D6 | 今日页：焦点任务正常显示、核心区无 ZIP 导出入口、日期/今日更多/学习清单可用、打开任务再返回状态正确 | 无真机 | 三页改动的真机观感未验证 |
| D7 | 计划页：日期分组、紧凑任务行、长标题与关键状态；滚动到后续日期、开详情再返回；大字号下主要操作不被遮挡 | 无真机 | 横屏大字号首屏任务行不可见的**已知欠账**仍只由模拟器证据描述 |
| D8 | 任务详情：本步动作/小测/计时入口可见；教材材料详情与任务情况说明可展开收起；展开后正文完整；返回与重进不丢草稿 | 无真机 | 折叠区真机交互未验证 |
| D9 | 桌面卡片入口：冷启动点击进入对应任务；返回/重进不重复创建任务或重复计时 | 无真机 | 桌面卡片修复真机未验 |
| D10 | 小测与写入边界：验证小测入口、已有试卷与已有结果显示正常 | 无真机 | 只读小测展示真机未验 |
| D11 | 真实提交/完成写入、修改学习时长或排程 | 无真机 **且** 未获用户提供的可写测试任务 | 按规程不得为凑全绿污染真实学习档案 |

## 3. 实际覆盖的是模拟器，不是真机

以下属于**上一轮（交付轮）已有的模拟器证据**，本轮未复跑、不因此声称真机验证：

- 设备：本线独占的 API33 模拟器 5590（AVD `yanxu-startup-write-fix-20261024`），另见 5592 / 5782（5782 属他线）。
- 改前 36/36、改后 36/36 张截图；改后采集+计划进入详情+导出 3/3 用例；自然进程恢复 4/4。
- 改前截图来源是**真实 2.0.27 基线包**（SHA-256 `00069dc9…`）装在该模拟器上；改后来源是本批候选包（SHA-256 `fedec4b1…`）。两者都**不是真机**。

发行轮另外补做的**模拟器覆盖升级**（同样**不是真机**）：正式 2.0.26 → 候选 2.0.28，`adb install -r` 不卸载、不清库、不清应用数据；
firstInstallTime 前后均为 `2026-10-25 10:23:13`；装机 base.apk SHA-256 与候选包逐字一致；任务/笔记草稿/书签/小测绑定/试卷草稿/小测成绩 6 类逐项一致并含 1 个故意反例；
冷启动/今日/计划/详情/返回/重进全部可达；桌面卡片冷启动无 `Navigation graph has not been set`、无 FATAL EXCEPTION；计数 13/13、遗漏 0。
原始证据在 `build/ui-density-polish-20261025/upgrade/` 与 `dist/validation/2.0.28/upgrade.json`。

## 4. 真机到位后可直接执行的最小步骤（供后续接手）

1. `adb devices -l` 确认出现非 `emu64x` 条目，记录型号与 Android 版本；**序列号不写入 Git**。
2. 在 App 内走原有导出入口生成完整 ZIP 备份，核对存在性、大小、必要条目（`checksums.json`、`preferences.json` 等）与可读性；备份置于仓库外安全位置，**不上传 Git**。
3. `adb install -r` 覆盖安装 `build/ui-density-polish-20261025/app/outputs/apk/release/app-release.apk`；**不卸载、不清库、不清应用数据**。
4. 记录安装前后 `firstInstallTime`、`versionName`/`versionCode` 与装机 `base.apk` 的 SHA-256，确认与候选包 `fedec4b1…` 一致、包名 `cn.yanxu.study` 与签名不变。
5. 按 D5–D10 逐条做**只读与导航**冒烟；写入类（D11）仅在用户明确提供可写测试任务时执行。
6. 任何一步不满足即停止并报告，不冒险继续。

## 5. 边界声明

- 本轮**没有**在真机上安装任何包，**没有**读取、修改或导出任何真实学习数据。
- 本记录不含设备序列号、私人学习内容、真实档案或私人截图。
- 真机、Android 16、TalkBack、真实模型调用、七天观察**均未验**。
