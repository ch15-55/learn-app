# 本轮交接（2.0.29 已发布）

用户已于 2026-10-25 明确授权把 2.0.29/code72 更新为正式 APK 并合入 main。分支 `task/ui-adaptive-polish-20261025`；正式包与发行清单已更新，未创建 GitHub Release 或 Tag。只做展示，不改题库、计时、排程、数据、签名或备份语义。

清单内实现与 API33 模拟器验收均已完成：今日页压缩页头、呈现完整任务名与本步动作、学习清单上移；计划页压缩页头及任务行并保留状态；任务详情长标题可滚动读完、计时前移、材料与辅助折叠；计划管理四个近义入口补充实际功能说明；底栏不随字号额外放大，提示条和系统导航区不再遮住任务主操作。

候选验收：选定 JVM 27/27；改后采集与四项补充设备用例各 1/1；改前改后截图各 64/64，64 对同名同尺寸，2/2 合成夹具一致，前后联系表均逐张复核。发行轮另实跑全量 JVM **101/101 类、758/758 例**，失败/错误/跳过 0，编译测试类遗漏 0；lint 0 错误、36 警告、2 提示；候选设备证据 **6 份/6 例**。

正式包：`dist/YanXu.apk` 与同字节别名 `dist/YanXu-debug.apk`，20,759,894 字节，SHA-256 `0460e7bf58018a7002b09d134b5c1410a05bdff5ca92498dc6d21d25691f4bf4`；产品来源 `a7ce95f37694dc2747f4901aab1141309bcfb6a6`，release 输入 220 文件、差异 0。包名 `cn.yanxu.study`，2.0.29/72，v2/v3 签名有效，证书未换。

覆盖升级：正式 2.0.28 → 2.0.29，API33 模拟器 emulator-5782，不卸载、不清库；firstInstallTime 不变，装机摘要一致，6 类学习数据逐项保留并含 1 个故意反例，计数 13/13、遗漏 0。发行门禁 ok=true、problems=0。升级脚本的 PowerShell 作用域、stderr 与 transient UI dump 失败已保留日志，修复后用新案例完整重跑，未把失败计为通过。

未验：真机、Android 16、TalkBack、真实 AI、七天观察、同档案性能、覆盖升级 A/B/C 三路径。完整证据见 [release-acceptance.md](release-acceptance.md)、[device-acceptance.md](device-acceptance.md) 与 `dist/validation/2.0.29/`。
