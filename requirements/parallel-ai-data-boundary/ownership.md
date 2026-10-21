# 并行 C 线所有权表：AI 本地数据修改边界专项

- 线名：并行 C（安全与一致性测试线）
- 分支：随当前共享分支 `task/app-fix-2.0.17-r217-and-assets`（未经协调不新建/切换分支）
- 建表时间：2026-10-21
- 依据：`AGENT_EXECUTION.md` 第 2 节（一条线一个分支、一行一个路径、只改自己那几行）

## 所有权

| 路径 | 负责线 | 状态 |
|---|---|---|
| `requirements/parallel-ai-data-boundary/` | 并行 C | 进行中 |
| `app/src/test/java/cn/yanxu/study/data/ParallelAiBoundaryAuditTest.kt` | 并行 C | 已新增 |
| `app/src/androidTest/java/cn/yanxu/study/ParallelAiBoundaryAuditDeviceTest.kt` | 并行 C | 已新增 |
| `app/src/main/**`（生产源码） | 发行/AI 线 | 不动 |
| `app/src/test/**`（既有共享测试类） | 各原线 | 不动 |
| `app/src/androidTest/**`（既有共享测试类） | 各原线 | 不动 |
| `drafts/**`、`dist/**`、`app/build.gradle.kts`、`tools/**`、`VERSIONING.md` | 各原线 | 不动 |
| 真实用户学习库 / 手机数据 | 用户 | 绝不读写 |

## 说明

- 本线只新增两个自有测试文件 + 自己目录下的证据与结论，不修改任何既有共享测试类、
  生产代码、构建配置、工具注册表、版本号与发行产物。
- 若发现产品缺陷，本线只提交**最小失败复现**与证据，交发行/AI 负责人决定是否修复；
  不把未经验证的修复混进本线候选，不改动主干代码。
- 本线不负责发版，不升版本号，不重建/覆盖 `dist/`。
