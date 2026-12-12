# Qwen 实时语音识别方案

状态：已实施

## 1. 目标

聊天页及旅行面板按住说话时，将 16 kHz、16-bit、单声道 PCM 实时发送到阿里云百炼
`qwen3-asr-flash-realtime`，边说边显示识别文字，松手后提交并返回最终文本。

不支持实时语音的 HONOR 系统识别服务不再参与 App 语音流程。

## 2. 安全边界

- 永久 `DASHSCOPE_API_KEY` 只保存在服务端。
- Flutter 通过 JWT 请求后端创建临时 API Key。
- 临时 Key 有效期 120 秒，且受用户级限流。
- 音频由 Flutter 直连阿里云 WebSocket，不经过业务服务器、不落盘、不记录日志。
- 每次语音会话最长 60 秒。

## 3. 配置

```yaml
dashscope:
  api-key: ${DASHSCOPE_API_KEY:}
  workspace-id: ${DASHSCOPE_WORKSPACE_ID:}
```

本地开发可在被忽略的 `config/application-local.yml` 中配置，密钥不要提交。

## 4. 临时会话接口

```http
GET /api/ai/asr/session
Authorization: JWT
```

返回：

```json
{
  "code": 0,
  "data": {
    "token": "st-****",
    "expiresAt": 1799999999,
    "workspaceId": "llm-****",
    "wsUrl": "wss://{WorkspaceId}.cn-beijing.maas.aliyuncs.com/api-ws/v1/realtime?model=qwen3-asr-flash-realtime",
    "model": "qwen3-asr-flash-realtime"
  }
}
```

后端使用永久 Key 调用：

```text
POST https://{WorkspaceId}.cn-beijing.maas.aliyuncs.com/api/v1/tokens?expire_in_seconds=120
```

每用户每分钟最多创建 5 个会话。

## 5. Flutter 协议

录音配置：

```text
PCM16
16000 Hz
单声道
最大 60 秒
```

麦克风会先于临时 Token/WebSocket 启动；连接期间产生的 PCM 分片先在 Flutter
内存中排队，收到会话建立完成后按顺序补发，避免第一句话丢失。

WebSocket 请求头：

```text
Authorization: Bearer <临时Token>
OpenAI-Beta: realtime=v1
```

连接后发送 Manual 模式配置：

```json
{
  "type": "session.update",
  "session": {
    "input_audio_format": "pcm",
    "sample_rate": 16000,
    "input_audio_transcription": {"language": "zh"},
    "turn_detection": null
  }
}
```

录音期间发送 `input_audio_buffer.append`。松手后依次发送：

```text
input_audio_buffer.commit
session.finish
```

实时预览使用：

```text
conversation.item.input_audio_transcription.text
preview = text + stash
```

最终结果使用：

```text
conversation.item.input_audio_transcription.completed.transcript
```

收到 `session.finished` 后关闭连接。

## 6. 计费

`qwen3-asr-flash-realtime` 按音频秒数计费：

- 华北2（北京）：0.00033 元/秒，约 1.19 元/小时。
- 实际费用以阿里云百炼控制台账单为准。

## 7. 联调结果

- 临时 Token 接口返回成功，有效期约 120 秒。
- 使用 16 kHz、单声道、16-bit PCM 测试音频完成 Manual 模式 WebSocket 联调。
- 实时 `text + stash` 逐步返回，最终 `transcript` 为“今天午餐花了二十元。”
