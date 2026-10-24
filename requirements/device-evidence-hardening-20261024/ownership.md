# 设备证据逐例核对补强

分支沿用本聊天task/device-compatibility-20261023，起点5005f0c33663a16872b1c03afbbefa8004c9f242。共享检出保持task/foundation-quiz-first10；不切分支，不建副本/worktree，不派Agent。

| 路径 | 负责线 | 状态 |
|---|---|---|
| tools/check_device_compatibility.py、tools/test_device_compatibility.py | 本聊天设备证据线 | 原有自有范围，逐例状态核对、运行前校验与失败留证 |
| requirements/device-evidence-hardening-20261024/ | 本线 | 所有权、回放复算与交接 |
| build/device-evidence-hardening-20261024/ | 本线 | 反例、自测、独立Git索引与原始输出，不提交 |

已有两工具与已推分支逐文件哈希一致，无新相关改动需checkpoint。App源码、其他线新题稿/用例/资产/发行文件不改、不代提。上轮34次采信结果本轮只读回放；不把回放当新增设备实跑。无需构建App，不抢占他线模拟器或设备。本线用独立索引分批提交并推送核SHA，遵守GIT_WORKFLOW.md与.gitignore。
