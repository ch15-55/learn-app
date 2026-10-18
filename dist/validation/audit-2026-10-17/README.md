# 严格使用审查 · 2026-10-17

50项确认问题、4项单独标识的待验证风险。19个首轮/追加场景与1个补充场景，共20个不同问题行为已复现；A13另外增强验证未来预习成绩影响增长。

- requirements/student-usability-audit.md：完整中文报告，含95处源代码链接及建议。
- findings.json：50项结构化问题，18项P1、30项P2、2项P3。
- observations.json：合并后的20项原始观察值。
- instrumentation.txt：首批15项；instrumentation-additional.txt：追加4项；两份按方法命名的instrumentation文件：A13增强与A20补充。
- audit-summary.json：数量、引用校验和未改动的发布APK哈希。
- UsabilityAuditProbeTest.kt：审查探针源代码。其断言用于确认缺陷存在，不能当作正确行为的回归标准。

复现：专用yanxu-test模拟器运行后，执行`python tools/audit_student_app.py`，可重跑全部20个场景。脚本仅临时加入Android测试源，完成后移除；业务数据使用独立内存数据库，不清空个人学习数据库。

`python dist/validation/audit-2026-10-17/build_report.py`从本审查资料重建报告并检查代码定位。审查未修改生产代码、未生成新版发布APK。
