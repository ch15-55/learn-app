# 2.0.3 验证证据索引

对象：`2.0.3 / versionCode 46`，APK SHA-256 `95749e21acfbe058c343dc40a224782dc3fed88701a7183b2ba9ed9d220bde11`，18,837,617 字节。全部设备结果均来自同一安装包（emulator-5564 / yanxu-independent1717-delivery，Android 13/API33），安装后拉回 `base.apk` 的哈希与构建产物相同。

| 文件 | 内容 |
|---|---|
| `TEST-*.xml` | JVM 63 类 445 项，0 失败 / 0 跳过 |
| `device-final-21.txt` | 2.0.3 新增 11 项 + 原 2.0.2 审计 10 项，21/21 通过 |
| `device-21-suites.txt` | 2.0.2 遗留 4 个套件 21 项，21/21 通过 |
| `device-1717-contract.txt` | 1717 契约 17 项，17/17 通过 |
| `device-1717-ui.txt` | 1717 UI 18 项，17 通过；C61 失败（保留失败，不宣称全绿） |
| `device-phoneguard.txt` | F09 真实无障碍管控 1/1 通过 |
| `reboot-seed.txt` / `reboot-verify.txt` | F09 真实模拟器重启前后两阶段各 1/1 通过 |
| `ui-203-home.png` | 首页“AI 助手”入口 |
| `ui-ai-unconfigured.png` | 未配置状态下的 AI 对话页 |
| `ui-203-me-ai.png` | 我的 → AI 与 DeepSeek 卡片 |
| `ui-203-settings-saved.png` | 保存密钥成功，输入框收起，明确“已保存” |
| `ui-203-test-connection.png` | 真实 DeepSeek `/models` 返回 401，显示“密钥无效”，无生成费用 |
| `ui-203-chat-failure.png` / `ui-203-chat-401.png` | 对话失败/重试；不重复插入原问题 |
| `ui-203-chat-history.png` | 历史会话列表 |
| `ui-203-session-reopen.png` | 杀进程后重开会话，历史与草稿恢复 |
| `ui-203-chat-context.png` | 任务上下文可见、可移除，显示将发送内容 |

限制：真实有效 Key 的生成、OCR、分类、课表、分题、目录、讲题、追问未执行；C61 未通过；真机 OPPO/Android 16/TalkBack/横屏全量未新增。
