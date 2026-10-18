# 1.5.0 验证

- 两份单元JUnit XML：12项通过。
- voice-smoke.txt：21项设备测试通过，含200句无重复持久化、点击切换、真实通知、通知跳转、自动顺延和数据保留。
- voice-smoke-initial.txt：保留首轮3项失败的原始输出；修正测试的日期范围与通知异步等待，最终21项全部通过。
- 截图：../../screenshots/voice-encouragement.png、voice-roast.png、voice-notification.png。
- 使用tools/voice_smoke.py复现，仅操作专用yanxu-test模拟器。
