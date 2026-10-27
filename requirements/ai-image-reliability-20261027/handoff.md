# AI 图片可靠性：交接

- 分支 `task/ai-image-reliability-20261027`；源码身份 2.0.31 / versionCode 74。**已作为本地正式包发布**（来源 `c5f58a4c22a42a18dd47de403c54de8a4568b9f7`，SHA-256 `bf11e8fc8298565489c3787f62b3b15bb81ca807ce73258c2650820d3f89c8b3`，20,776,274 字节），包名、签名与学习数据结构未改。发行身份、门禁与覆盖升级证据见[发行交接](ai-apk-release-20261027/handoff.md)。
- 基线 `b4ed0cc8f84c798f3eb209576e656f27f73834f6`；接手未交付快照 `4ae51f7d1f509bfd0e09de9fb3bac673624703ff` 已推送；本轮功能改动提交为 `c5f58a4c22a42a18dd47de403c54de8a4568b9f7`。原有不相关审计和提示词改动保留在工作区，未提交。
- 官方核验：DeepSeek Vision 文档 2026-10-27；`deepseek-flash` 的 Chat Completions 在 user content 中使用 text 和 image_url/data URL，支持 JPEG、PNG、GIF、WebP，官方 inline 单图 32MiB、请求体 48MiB、边长 8192px。App 采用更保守的本地限制。https://api-docs.deepseek.com/guides/vision/
- 聊天图片与文字同发，显示数量、去向、费用，发送及重试前确认；失败保留附件和原问题，超时/中断说明可能计费。紧凑界面可管理图片；压缩会影响细小文字。工具续答可能再次发送图片，确认时明示。
- OCR 依实际格式和尺寸校验，识别文字先核对校正再保存；课表图片校验与候选编辑后应用，空结果/失败保留旧候选；错题图缺失、过大或格式异常不再静默丢弃继续发送。模型结果不自动视为客观成绩。
- 材料只读内容不能授权写入；材料轮用户明确授权时，再以原话中的领域与动作限制工具，拒绝跨领域/跨动作写入；已有确认、事务、冲突与撤回保护保留。不明或复杂表述可能保守拒绝，需用户明确重述。
- JVM：`gradlew.bat --offline :app:testDebugUnitTest`，JUnit XML 读取 **102/102 测试类、796/796 例**，失败/错误/跳过各 0；期望类数来自 102 个含 @Test 的源文件。含合成图片与假传输的 OCR、课表、错题成功、断网、截断测试。XML 位于 `app/build/test-results/testDebugUnitTest/`。
- API33 自有模拟器 `yanxu-ai-image-20261027`，debug 包：最终同一源码设备回归 **34/34 例**，失败/跳过 0；图片与聊天链路 10、确认弹窗 1、授权/确认/撤回边界 17、聊天查询及撤回 3、界面可达及返回 3。XML 位于 `app/build/outputs/androidTest-results/connected/debug/`。之前界面测试曾失败或中断，修正和复测后以上结果仅属于本次 debug 包。设备测试使用合成图片和假传输。
- **真实服务未验证**：没有获授权的真实调用密钥和费用预算；**真机未验证**。系统图片选择器的完整人工选择、真实图片理解准确率、真实进程强杀后的恢复、OCR/课表 UI 全流程的成功与失败尚未全覆盖；现有恢复测试模拟重建状态。未修改题库、小测或已有私人学习记录。
- 使用 JDK 17、仓库正常模块 build 目录；临时模拟器和证据在 `build/ai-image-reliability-20261027/`，公开发行证据在 `dist/validation/2.0.31/`。本记录仍不代表真实模型调用或真机验证；正式包是本地 Release 产物，未创建 GitHub Release/Tag。接手第一步：核对 Git 提交与远端 SHA，按需安排真实服务与真机验收。
