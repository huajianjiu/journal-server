# 行程截图识别技术方案

状态：已实施（后端接口、视觉调用、Flutter 上传链路与自动化测试已完成；真实票据图片待验收）

目标：用户在“添加行程”中从相册选择车票、机票或行程截图，服务端识别图片并返回
`TripModel` 草稿，用户确认后再通过现有 `/travel/save` 保存。

## 1. 当前报错原因

Flutter 当前流程：

```text
相册/拍照选择图片
-> multipart POST /ai/parse
-> 将 data 转换为 TripModel
-> 打开“确认行程信息”弹窗
```

服务端当前只有：

```text
GET /ai/image
```

该接口是“生图”能力占位，不是图片识别。`AIController` 中没有任何
`POST /ai/parse` 路由，因此图片选择完成后请求 `/api/ai/parse` 会返回 404。

所以当前“相册选择报错”最主要的直接原因是服务端缺少 `/ai/parse`，不是账单接口问题。

如果错误发生在相册尚未打开时，才需要单独检查系统相册权限；当前 iOS
`NSPhotoLibraryUsageDescription` 和 `NSCameraUsageDescription` 已存在。

## 2. 实现范围

本批次实现：

- 单张图片上传。
- 车票、机票、出行订单截图字段提取。
- 返回可编辑的行程草稿。
- 识别失败、文件过大、格式不支持等明确错误。
- 用户确认后复用现有行程保存接口。

本批次不实现：

- 一次上传多张图片并自动合并。
- 自动保存，不经过用户确认。
- 火车票真伪校验。
- 订单实时查询或第三方购票平台同步。
- 永久保存原始截图。

## 3. 模型能力选择

DeepSeek 当前官方文档说明 `deepseek-flash` 已支持图片输入，使用 OpenAI 兼容
Chat Completions，图片可通过 Base64 data URL、外部 URL 或 Files API 提供。

本项目已有 `deepseek-flash` 和统一 `DeepSeekUtils` 调用层，因此本批次采用：

- 模型：现有配置 `deepseek.model`，默认 `deepseek-flash`。
- 传输：服务端读取上传文件后在内存中 Base64 编码。
- 不把用户截图上传到七牛，也不生成公开图片 URL。
- 不使用 Files API；单张行程截图的 Base64 请求规模足够小。

## 4. API 契约

### 4.1 接口

`POST /ai/parse`

请求：

- Header：`Authorization: <JWT>`
- Content-Type：`multipart/form-data`
- Form 字段：`file`

所有登录用户都可以调用，不依赖 `activityId`。

### 4.2 成功响应

保持 Flutter 当前预期，`data` 直接是行程对象：

```json
{
  "code": 0,
  "msg": "success",
  "data": {
    "id": null,
    "index_order": null,
    "type": "Train",
    "status": "Pending",
    "transport": {
      "number": "G1234",
      "duration": ""
    },
    "departure": {
      "city": "上海",
      "station_airport": "上海虹桥",
      "time": "08:15",
      "date": "2026-12-20",
      "gate_platform": "8A"
    },
    "arrival": {
      "city": "北京",
      "station_airport": "北京南",
      "time": "12:30",
      "day_diff": 0
    },
    "finance": {
      "seat_class": "二等座",
      "seat_detail": "12车05A"
    },
    "meta": {
      "remark": ""
    }
  }
}
```

`/ai/parse` 只生成草稿，不写数据库，因此 `id/index_order` 为空。

### 4.3 失败响应

| 场景 | 建议错误码 | 文案 |
| --- | ---: | --- |
| 未上传文件 | 401 | 请选择行程截图 |
| 文件为空 | 401 | 图片内容为空 |
| 格式不支持 | 401 | 请选择 JPEG、PNG、GIF 或 WebP 图片 |
| 文件过大 | 413 | 图片过大，请压缩后重试 |
| 模型未识别出有效行程 | 405 | 未识别到有效行程信息 |
| AI 服务异常 | 405 | 行程识别失败，请稍后重试 |
| 调用频率过高 | 新增 AI 限流码 | 操作过于频繁，请稍后再试 |

## 5. 图片限制

DeepSeek 官方限制支持 JPEG、PNG、GIF、WebP，单图最大 32 MiB。本项目应使用更小的业务限制：

- 单文件最大 10 MiB。
- 单边最大 4096 像素。
- 只接受 JPEG、PNG、GIF、WebP。
- 格式根据文件魔数判断，不信任文件名和客户端 MIME。
- 服务端设置：

```yaml
spring:
  servlet:
    multipart:
      max-file-size: 10MB
      max-request-size: 12MB
```

Flutter 现有 `image_picker` 使用 `maxWidth: 1920` 和 `imageQuality: 70`，通常已满足要求。
需要在客户端补充：

- 选择后先检查文件大小。
- 超过限制时提示压缩，不上传。
- 上传期间禁用“重新选择”和重复提交。
- 遇到 HEIC 等不支持格式时给出明确提示。

## 6. 服务端实现

### 6.1 路由

在 `AIController` 增加：

```java
@Authorization
@PostMapping(value = "/parse", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
Result<TravelVO> parseTravel(
    @RequestPart("file") MultipartFile file,
    @UserId String userId
);
```

不添加 `@Log`，避免 `LogAspect` 将文件参数或 Base64 内容写入 `user_log`。

### 6.2 分层

建议新增：

```text
service/TravelImageParseService.java
service/TravelImageParseService.Impl 或并入现有 AiService
controller/vo/TravelVO.java 复用
```

为降低耦合，推荐：

```text
TravelImageParseService
  TravelVO parse(byte[] imageBytes, String mimeType)
```

其内部调用 DeepSeek 视觉能力。Controller 只负责上传校验和 `Result` 包装。

### 6.3 DeepSeek 视觉请求

`ChatMessage.content` 当前是字符串，不应为了视觉接口把所有已有文本调用改成动态类型。
建议在 `DeepSeekUtils` 增加独立方法：

```text
ChatMessage chatVision(
    String model,
    String systemPrompt,
    byte[] imageBytes,
    String mimeType
)
```

请求消息格式：

```json
{
  "role": "user",
  "content": [
    {
      "type": "text",
      "text": "<结构化提取提示词>"
    },
    {
      "type": "image_url",
      "image_url": {
        "url": "data:image/jpeg;base64,<...>",
        "detail": "high"
      }
    }
  ]
}
```

继续使用：

- `thinking.type = disabled`
- `response_format.type = json_object`
- 非流式调用

视觉接口可以复用当前 60 秒读超时；如果测试发现大图稳定超时，再提高到 90 秒，
不预先加入异步任务或消息队列。

## 7. 提取提示词

提示词必须以“只提取可见事实”为首要原则：

```text
你是交通行程票据识别器。识别图片中的车票、机票或行程订单。
只输出一个 JSON 对象，不要解释，不要使用 Markdown。
看不清或图片中没有的字段返回空字符串，不要猜测。

必须输出：
{
  "type": "Train 或 Flight",
  "status": "Pending",
  "transport": {
    "number": "车次或航班号",
    "duration": "图片明确显示的时长，否则为空"
  },
  "departure": {
    "city": "出发城市",
    "station_airport": "出发站/机场",
    "time": "HH:mm",
    "date": "yyyy-MM-dd",
    "gate_platform": "站台/登机口，否则为空"
  },
  "arrival": {
    "city": "到达城市",
    "station_airport": "到达站/机场",
    "time": "HH:mm",
    "day_diff": 0
  },
  "finance": {
    "seat_class": "席别/舱位，否则为空",
    "seat_detail": "座位号，否则为空"
  },
  "meta": {
    "remark": ""
  }
}

规则：
- 铁路票用 Train，机票/机场相关票用 Flight。
- 到达标记“次日”“+1天”时 day_diff=1。
- 日期必须补零为 yyyy-MM-dd，时间必须补零为 HH:mm。
- 车辆类型不确定时优先根据“车次/航班号、站/机场”等明确线索判断。
- 不要在 remark 中复制整张票，只保留对出行有用的额外信息。
```

服务端对模型输出再执行字段归一化和类型校验，不能直接信任模型 JSON。

## 8. 解析后归一化

服务端处理：

- `type` 只接受 `Train/Flight`，其他值映射为 `Train`。
- `status` 固定为 `Pending`。
- 时间去除 `次日` 等前缀，只保留 `HH:mm`。
- 日期无法解析时返回空字符串，让用户补录。
- `day_diff` 只接受 `0..7`，异常时归零。
- 所有字段裁剪首尾空格。
- 字段长度遵守 `TravelService` 的保存约束。
- 如果 `type/date/time/number/depCity/arrCity` 全部为空，视为识别失败。
- 部分识别成功时仍返回草稿，由用户在确认弹窗中补全。

## 9. 幂等与重试

- `/ai/parse` 只读图片、不写业务数据，本身幂等。
- UI 层在上传期间禁用按钮，防止重复付费调用。
- 不建立解析记录表。
- 不建立独立重试表或异步补偿任务。
- 网络失败由用户重新选择/重试即可。
- 视觉模型调用可以在 `DeepSeekUtils` 内保留一次短超时后的手动重试吗？
  本批次不默认自动重试，避免同一图片重复计费；仅把明确可重试的 5xx/超时转换为前端提示。

## 10. 安全与隐私

- 必须登录后调用。
- 图片只在内存中处理，识别完成后释放，不保存到磁盘或对象存储。
- 不把 Base64 图片写入日志。
- 不记录完整识别文本，仅记录 `userId`、文件大小、耗时和结果码。
- 限制单文件大小和每日/分钟级调用频率。
- 前端提示用户图片仅用于本次行程识别。
- 如果后续产品要求保存原图，应单独设计用户授权、保留期限和删除机制。

限流建议使用现有 Redis，不增加数据库表：

```text
travel:parse:{userId}:{yyyyMMddHHmm}
```

初期限制可设为每用户每分钟 5 次；具体额度根据真实使用调整。

## 11. Flutter 对接

现有调用路径保持 `/ai/parse`，主要调整：

1. 上传前检查文件大小和格式。
2. `MultipartFile` 明确 filename 与 contentType。
3. 上传中增加 `_parsingTripImage` 状态，防止重复点击。
4. 服务端 `code != 0` 时展示 `msg`，不要统一显示“网络错误”。
5. 成功后用 `TripModel.fromJson` 解析 `data`，直接打开现有确认弹窗。
6. 用户确认后继续调用 `/travel/save`，识别接口本身不保存。
7. 图片解析和保存使用两份独立 loading，避免用户误以为解析已经完成保存。
8. iOS 的相册和相机用途说明改为真实业务文案，当前相机说明仍是
   `your usage description here`，正式发版前必须替换。

## 12. 测试方案

### 12.1 Controller 单测

- 无文件返回参数错误。
- 空文件返回参数错误。
- 超过 10 MiB 返回文件过大。
- 非图片魔数返回格式错误。
- 有效文件调用解析 Service 并返回 `Result<TravelVO>`。

### 12.2 Service 单测

- 模拟模型返回合法火车票 JSON。
- 模拟模型返回合法机票 JSON。
- 模型输出 Markdown 代码块时仍能提取 JSON 或明确失败。
- 字段缺失时不抛异常。
- 无效日期/时间归一化。
- 模型服务异常返回统一业务错误。

### 12.3 Flutter 测试

- 相册选择成功但接口失败时，页面恢复可操作状态。
- 接口成功时打开行程确认弹窗。
- 上传中重复点击不会发起第二次请求。
- 大文件在本地被拦截。
- `TripModel.fromJson` 能处理缺失字段。

### 12.4 真机验收

至少准备：

- 中文高铁票截图。
- 国内航班订单截图。
- 带“次日到达”的票。
- 模糊或被裁切的图片。
- 非交通图片。

验收：

- 相册和拍照都能打开。
- Network 中不再出现 `POST /api/ai/parse 404`。
- 识别结果可由用户修改后保存。
- 失败时页面不崩溃且错误可理解。

## 13. 实施顺序

1. 增加 multipart 配置和 `/ai/parse` 路由。
2. 扩展 DeepSeek 视觉调用方法。
3. 实现图片校验、解析和字段归一化。
4. 增加 Controller/Service 测试。
5. 调整 Flutter 上传状态和错误提示。
6. 使用真实票据图片完成联调。

## 14. 明确不做

- 不建立“图片识别任务”表。
- 不引入异步队列和轮询任务。
- 不自动重试付费视觉请求。
- 不将截图永久上传到七牛。
- 不在 AI 无法确认时编造日期、站点或座位信息。

## 15. 实施记录

更新时间：2026-12-12

已完成：

- `POST /ai/parse` multipart 接口、JWT 鉴权、10 MiB 限制、JPEG/PNG/GIF/WebP
  魔数校验，以及每用户每分钟 5 次的 Redis 限流。
- `DeepSeekUtils.chatVision` 使用 `deepseek-flash`、Base64 data URL、
  `thinking.type=disabled`、`response_format.type=json_object` 和非流式请求；
  原有纯文本 `ChatMessage` 调用保持不变。
- `TravelImageParseService` 负责“只提取可见事实”的提示词、Markdown JSON
  容错、日期/时间/字段长度和 `day_diff` 归一化；只返回草稿，不写数据库。
- Flutter 上传前检查大小与魔数，multipart 显式 filename/MIME；重复上传门闩、
  独立解析 loading、文件/网络/服务端/响应错误提示，以及确认后才保存的流程。
- iOS 相册和相机用途说明已改为车票、机票、行程单识别说明。

验证结果：

- `mvn test`：38 个测试通过。
- Flutter 相关测试：12 个通过；定向 `flutter analyze` 无问题。
- 本地真实 JWT multipart smoke：未登录、无文件、伪造格式和有效 PNG 均符合契约；
  有效 PNG 已实际调用 DeepSeek 视觉接口，因不是行程图片返回
  “未识别到有效行程信息”。
- 服务日志只包含用户、文件大小、耗时和结果码，不包含图片字节或 Base64。

未完成：

- 中文高铁票、国内航班订单、次日到达票和裁切图片的真实识别验收。
- Flutter 真机相册/拍照、重复点击和失败提示验收。
- Debug APK 构建被项目现有 Gradle 8.11.1/Android Gradle Plugin 与当前 Flutter
  版本要求不兼容阻塞；跳过依赖校验后仍在 AGP DSL 阶段失败。
