真实 DeepSeek 闭环验收 —— 设备实跑失败证据（2026-10-21）

【本文件是失败证据，不是通过证据】

被测包：2.0.13 / versionCode 56，base.apk SHA-256 8757abe5751f6fb3cd1160c83f4204fd017c024f46edd196caeb6cee9c4afa46
设备：emulator-5610 / AVD yanxu-205-review / API 33
测试 APK：cn.yanxu.study.test（release 变体，与正式包同一证书 aeed2376…）
命令：
  adb -s emulator-5610 shell am instrument -w -e ownedAvd yanxu-205-review \
    -e class cn.yanxu.study.SimulatedModelChatClosureTest \
    cn.yanxu.study.test/androidx.test.runner.AndroidJUnitRunner

结果：Tests run: 8,  Failures: 1

失败用例：C1_readOnlyIntentBlocksEveryWrite
失败断言：等待「没有执行」超时。屏幕文本：

    AI 助手
    DeepSeek · 多轮对话
    配置密钥后即可提问
    去设置
    今天想弄懂什么？
    直接提问，或添加题目图片。
    回答仅供学习参考，不会改动你的学习记录。
    会话已不存在，请新建对话
    知道了

【现象判定】
1. 用户在 AI 助手页发第一条消息时，App 弹出「会话已不存在，请新建对话」，这条消息**没有发出去**。
2. 同一屏显示空状态「今天想弄懂什么？」，说明**刚创建的会话从会话列表里消失了**。
3. 错误文案出自 app/src/main/java/cn/yanxu/study/ui/StudyViewModel.kt:1038
   （`sendChat` 里 `chatSessions.value.find{it.id==sessionId}` 为空）。
4. 机制：聊天页进入时 `LaunchedEffect(Unit){ vm.refreshChats() }` 与
   `LaunchedEffect(sessionId){ vm.newChat(...) }` 并发启动。
   `refreshChats()`（StudyViewModel.kt:892-912）用一次**可能早于 newChat 提交**的库读取，
   在第 910 行整体覆盖 `chatSessions.value`：
       chatSessions.value = repaired.sortedByDescending{it.updatedAt}
   `newChat()`（StudyViewModel.kt:914-925）先创建会话再把会话写进列表。
   两者交错时，refreshChats 的**旧快照**会在 newChat 之后落地，把新会话整个抹掉。
   库越大（会话/消息越多）读得越慢，窗口越容易命中——本轮在设备数据变多后开始出现。
5. 严重度：低。文字仍留在输入框，用户可以重发或新建对话；但这是**用户正常操作被 App 拒绝**，
   且报错文案把"会话还在"说成"会话已不存在"。

【为什么不是测试假象】
- 报错文案与触发点都在 App 自己的代码里，不是断言写错。
- 该错误只在 App 自己把会话从列表里抹掉后才会出现；测试没有删除会话。
- 同一批里另外 7 个用例通过，因为它们的用例没有踩到这个时间窗。

【本轮处理】
- 先保留本文件作为最小失败证据，再修 StudyViewModel.refreshChats() 的覆盖写。
- 修复后重新构建、安装并复跑；新旧两批结果分开记录。
