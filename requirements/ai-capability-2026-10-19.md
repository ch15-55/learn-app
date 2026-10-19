# DeepSeek 联网能力核对（2026-10-19）

本轮 F01/F08 接入前按官方文档核对，记录当时的接口、模型、输入能力与限制。价格与模型名可能变化，以官方页面为准。

## 核对结论

| 项目 | 结论 | 来源 |
|---|---|---|
| 接口 | OpenAI 兼容 `POST https://api.deepseek.com/chat/completions` | [Chat Completions API](https://api-docs.deepseek.com/zh-cn/api/create-chat-completion) |
| 当前模型名 | `deepseek-flash`（`deepseek-v4-pro` 不支持图像理解） | [模型 & 价格](https://api-docs.deepseek.com/zh-cn/quick_start/pricing/) |
| 图像输入 | `deepseek-flash` 支持 JPEG/PNG/GIF/WebP；`content` 用块数组，`image_url` 支持 base64 data URL、公网 URL、Files API | [图像理解](https://api-docs.deepseek.com/zh-cn/guides/vision/) |
| 图像限制 | 单图 32MiB（base64/URL），请求体 48MiB，单请求最多 600 张，单边最长 8192px；图片只能放在 `user` 消息 | 同上 |
| 结构化输出 | `response_format={"type":"json_object"}`；prompt 必须含 `json` 字样并给样例；JSON 模式可能返回空 content | [JSON Output](https://api-docs.deepseek.com/zh-cn/guides/json_mode/) |
| 错误码 | 400 格式、401 认证、402 余额、422 参数、429 速率、500 服务、503 繁忙 | [错误码](https://api-docs.deepseek.com/zh-cn/quick_start/error_codes/) |
| 计费 | 按输入/输出 token 计费；空闲时段约为高峰一半；实际以账单为准 | [模型 & 价格](https://api-docs.deepseek.com/zh-cn/quick_start/pricing/) |

## 本项目的实现边界

- 只用官方 OpenAI 兼容接口，不引入第三方 OCR/云盘。图片由 App 直接以 base64 发送给 DeepSeek，没有自建后端；因此**不能承诺服务端删除或零留存**。
- 每次上传前显示服务、端点、模型、将发送的文字/图片范围和费用提示；超时/限流/认证/额度/空响应分别处理；超时与 500 视为“结果未知”，不会自动重发。
- 密钥使用 Android Keystore AES/GCM 加密后保存在本机，不进入学习 ZIP、源码、日志或 Git；换机/恢复出厂后需重新填写。
- 请求按题干/角色图/修订号生成指纹，旧响应不能覆盖新内容；同一次请求进行中重复点击不会重复发送。
- 没有真实 API Key，因此**本轮没有执行真实付费调用**。客户端、错误路径、JSON 校验和状态机使用假传输测试；真实调用与账单结果列为未验证项。
- 图片识别质量取决于实际照片与模型；看不清/缺条件时模型应写入 `unclear`/`needs`，应用不把猜测当确定答案。
