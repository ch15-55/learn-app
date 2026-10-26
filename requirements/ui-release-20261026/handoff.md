# 2.0.30 / versionCode 73 本地正式 APK

2026-10-26；用户本轮要求“找寻界面问题并修复，并推出下一轮 APK”。分支 `task/inspect-fix-20261026`。已更新本地正式安装包及发行清单；未创建 GitHub Release/Tag，未合 main。

## 界面改动与本包范围

今日后续任务列表使用的 TaskCard 在大字号窄宽度下，科目标签会挤掉时长。改为先为时长分配空间，时长保持单行，科目标签最多两行并省略超长内容。

本包同时纳入自正式 2.0.29 之后已经提交的修复：PDF 旧偏移导致空白、系统返回未保存阅读位置、长标题挤掉返回按钮；桌面卡片重复点击/切换任务失效；PDF 非有限状态、AI/OCR 类型与置信度、裁剪框 Locale/字段/精度边界。题库资产与正式 2.0.29 完整 Git 差异为空，本轮未改学习内容、包名或签名。

## APK 身份与输入

- `dist/YanXu.apk` 与 `dist/YanXu-debug.apk` 为同字节 Release：**2.0.30 / code73**，**20,759,894 字节**。
- SHA-256：`e72eae3d696534edca37833d0f65cfae31862a078eb8aae2f5b7ffd01aa9e97d`。
- package `cn.yanxu.study`，minSdk26、targetSdk36，无 application-debuggable；v2/v3 签名有效。
- 证书 SHA-256：`aeed2376d4acb45ef781eeeb96b75f3ca6074626935b85504fbe1ff6f3c61ec9`，与旧正式包相同。
- 产品构建来源 **74978fecd09848373808d67968377e3014240f90**。release 输入 **220/220 文件、差异 0**，指纹 `476fead309308febde3dde6e97c2f011344a6d2a297ac96c288f51a0353bf310`。
- 设备测试随后仅修正语义定位、文字边界测量和截图，实际使用 **ce0ff8f**。产品与 JVM 输入保持相同，device 输入 115 文件的实际指纹差异在 `manifest.provenance` 单列，不把旧设备测试输入写成现用输入。
- JDK Temurin 17.0.20.1；原目录构建，正常 `app/build/` 输出，无副本/worktree。门禁改为从仓库根目录用相对路径调用 SDK，不再复制候选 APK 到仓库外。路径正例/反例纳入检查器自测。

## 本轮实跑

构建：`gradlew.bat :app:assembleRelease :app:assembleReleaseAndroidTest :app:testDebugUnitTest :app:lintDebug -PyanxuTestBuildType=release --console=plain` 成功。

| 检查 | 结果 |
| --- | --- |
| JVM | **101/101 类、771/771 例**，失败/错误/跳过 0；逐份核对 testcase 数与 XML tests 属性，编译测试类与 XML 类名集合相同，遗漏 0 |
| lint | **0 错误、49 警告、2 提示**，从本轮 XML severity 复算 |
| 任务卡组件 | **2/2**，220dp/2.0 字号、180dp/1.6 字号；时长可见、单行，实际文字边界在布局内；截图 2/2 已看 |
| PDF 组件 | **3/3**，真实 PDF 像素与合法偏移、系统返回保存、长标题返回按钮 |
| 桌面卡片真实入口 | **1/1**，同任务重进、不同任务切换、计时会话保持、笔记页重建与任务身份 |
| 升级读回 | **1/1**，6 类学习数据及缺草稿故意反例 |
| 总设备证据 | **4/4 份、7/7 例**，同一 release APK；旧包播种与失败诊断不计入本包通过 |
| 检查器自测 | package_validation **38/38**；仓库卫生 **9/9**；用户观察 **8/8**；本批运行脚本正例 **1/1**、反例 **4/4** |
| 发行门禁 | check-only 与实际发行均 **ok=true、problems=0**；check-only 按脚本原约定退出码为 2，实际发行退出码为 0 |
| 正式身份 | aliases **2/2** 同字节；仓库卫生 **6/6 文件、遗漏 0**，实包摘要核验通过 |

设备为 API33 合成模拟器 `emulator-5784` / `yanxu-upgrade-a-20261025`，不是实机。任务卡/PDF 为组件测试，不冒充全 App 入口覆盖。原始产物在 `build/ui-release-20261026/` 与正常 `app/build/`，精简公开证据在 `dist/validation/2.0.30/`。公开文本仅统一换行与行尾空格，未改变测试数字；原始输出保留。

## 覆盖升级

case `r230-20261026-b`：正式 2.0.29 → 本包，`adb install -r`；升级段不卸载、不清库。firstInstallTime 前后均为 **2026-10-24 16:57:21**，前/后原始记录已保存。装机 base.apk 与本包摘要一致。

逐身份读取任务、笔记草稿、书签、小测绑定、试卷草稿、小测成绩；并验证“缺草稿必须拒绝”。加安装时间与装机摘要，共 **9/9 项检查**。后续独立 Widget 用例准备的是另一组合成夹具，其清合成库行为在升级读回之后，不算升级步骤。

## 失败与边界

早期测试取到合并卡片的文字布局，随后单行文本的 didOverflowWidth 也出现误判。最终直接定位非合并的时长文字，核对可见性、行数和实际文字边界，并看截图；不是删除可见性要求。修正后的测试在**旧正式包 2.0.29 上 2/2 失败（时长实际不可见）**，同一测试在本包 **2/2 通过**。旧包负例见 `baseline-corrected-layout.log`。

初次 AVD 启动 offline、系统拒绝把 code73 降回72、前述测试误判均保留日志，未记通过。原模拟器数据保留，改用已存在的闲置合成 AVD 完成 B 轮升级；B 轮只在补修设备测试后续跑，APK 字节未变，before/after 原始记录持续保留。失败日志见 `baseline-singleline-device.log`、`task-card-a.log`、`layout-diagnosis.log` 与 `release-device-run-b.log`。

未验：真机、Android16、TalkBack、真实模型、七天观察、性能测量、升级 A/B/C 各3次。未把模拟器写成真机、未继承历史通过。本地正式包 2.0.25 保留；2.0.29 基线副本在本批 build 目录，未上传 Git。

## 交接

本次版本只升一次。VERSIONING 按常驻规则保留当前与最近两版详情，更旧记录移入 requirements/history，历史报告不改成新版本。

开工已有 audit-table 换行差异、未跟踪文档及截图未动。只提交本批明确路径与公开发行证据，不上传 APK、缓存、私人档案、密钥或助手状态。最终按 GIT_WORKFLOW 推任务分支并核远端 SHA；回执区分本地正式 APK 与 Git 源码备份。无在飞 Agent；结束关闭本轮启动的模拟器。
