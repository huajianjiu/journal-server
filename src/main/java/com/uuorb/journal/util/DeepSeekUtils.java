package com.uuorb.journal.util;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.uuorb.journal.model.llm.ChatMessage;
import lombok.NonNull;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * DeepSeek（OpenAI 兼容协议）调用封装。
 * <p>
 * 与原来 Kimi 实现的差异，有三处必须注意：
 * <ol>
 *     <li>鉴权头必须带 {@code Bearer} 前缀（Kimi 接受裸 key）；</li>
 *     <li>JSON 模式要用标准的 {@code response_format}，且只对需要 JSON 的接口开启；</li>
 *     <li>思考模式默认开启，短文本场景要显式关闭，否则流式接口会长时间没有内容。</li>
 * </ol>
 * 文档：<a href="https://api-docs.deepseek.com/zh-cn/">https://api-docs.deepseek.com/zh-cn/</a>
 */
@Slf4j
@Component
public class DeepSeekUtils {

    @Value("${deepseek.key:}")
    private String apiKey;

    @Value("${deepseek.base-url:https://api.deepseek.com}")
    private String baseUrl;

    private static final MediaType JSON_MEDIA = MediaType.get("application/json; charset=utf-8");

    private final OkHttpClient client = new OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build();

    private String chatUrl() {
        return StrUtil.removeSuffix(baseUrl, "/") + "/chat/completions";
    }

    private String ttsUrl() {
        return StrUtil.removeSuffix(baseUrl, "/") + "/v1/tools/tts";
    }

    /**
     * 非流式对话。
     *
     * @param jsonMode 是否要求模型返回 JSON。只有结构化抽取需要，自由文本（夸夸/问候）必须传 false，
     *                 否则模型会把整段回复包成 JSON 字符串。
     */
    @SneakyThrows
    public ChatMessage chat(@NonNull String model, @NonNull List<ChatMessage> messages, boolean jsonMode) {
        assertApiKey();

        JSONObject body = buildBody(model, messages, false, jsonMode);
        return executeChat(body);
    }

    /**
     * 视觉对话。图片只以 Base64 data URL 放在本次请求体中，不写入日志或存储。
     */
    @SneakyThrows
    public ChatMessage chatVision(
        @NonNull String model,
        @NonNull String systemPrompt,
        @NonNull byte[] imageBytes,
        @NonNull String mimeType
    ) {
        assertApiKey();

        JSONArray messages = new JSONArray();
        JSONObject systemMessage = new JSONObject();
        systemMessage.put("role", "system");
        systemMessage.put("content", systemPrompt);
        messages.add(systemMessage);

        JSONArray userContent = new JSONArray();
        JSONObject promptPart = new JSONObject();
        promptPart.put("type", "text");
        promptPart.put("text", "请严格按系统规则识别这张行程图片，只输出要求的 JSON 对象。");
        userContent.add(promptPart);

        JSONObject imagePart = new JSONObject();
        imagePart.put("type", "image_url");
        JSONObject imageUrl = new JSONObject();
        imageUrl.put("url", "data:" + mimeType + ";base64,"
            + Base64.getEncoder().encodeToString(imageBytes));
        imageUrl.put("detail", "high");
        imagePart.put("image_url", imageUrl);
        userContent.add(imagePart);

        JSONObject userMessage = new JSONObject();
        userMessage.put("role", "user");
        userMessage.put("content", userContent);
        messages.add(userMessage);

        JSONObject body = buildBody(model, messages, false, true);
        return executeChat(body);
    }

    private ChatMessage executeChat(JSONObject body) throws IOException {
        Request request = new Request.Builder().url(chatUrl())
            .post(RequestBody.create(JSON.toJSONString(body), JSON_MEDIA))
            .addHeader("Authorization", "Bearer " + apiKey)
            .build();

        try (Response response = client.newCall(request).execute()) {
            String responseBody = response.body() == null ? StrUtil.EMPTY : response.body().string();
            if (!response.isSuccessful()) {
                throw new IOException("DeepSeek 调用失败: HTTP " + response.code() + " " + responseBody);
            }
            JSONObject message = extractMessage(responseBody);
            if (message == null) {
                throw new IOException("DeepSeek 返回缺少 choices[0].message: " + responseBody);
            }
            return JSON.parseObject(message.toJSONString(), ChatMessage.class);
        }
    }

    /**
     * 流式对话，逐段把增量内容写入 outputStream。
     */
    @SneakyThrows
    public void chatInStream(@NonNull String model, @NonNull List<ChatMessage> messages, OutputStream outputStream) {
        assertApiKey();

        JSONObject body = buildBody(model, messages, true, false);

        Request request = new Request.Builder().url(chatUrl())
            .post(RequestBody.create(JSON.toJSONString(body), JSON_MEDIA))
            .addHeader("Authorization", "Bearer " + apiKey)
            .build();

        Response response = client.newCall(request).execute();
        if (!response.isSuccessful()) {
            String err = response.body() == null ? StrUtil.EMPTY : response.body().string();
            log.error("DeepSeek 流式调用失败: HTTP {}, {}", response.code(), err);
            writeAndFlush(outputStream, "AI 服务暂时不可用");
            response.close();
            return;
        }

        try (Response closeable = response;
             BufferedReader reader = new BufferedReader(closeable.body().charStream())) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (StrUtil.isBlank(line)) {
                    continue;
                }
                // 兼容响应体直接返回错误 JSON（非 SSE 流）的情况
                JSONObject json = tryParseObject(line);
                if (json != null) {
                    JSONObject error = json.getJSONObject("error");
                    if (error != null) {
                        log.error("DeepSeek 返回错误: {}", error.getString("message"));
                        writeAndFlush(outputStream, error.getString("message"));
                        return;
                    }
                }
                if (!line.startsWith("data:")) {
                    continue;
                }
                String payload = StrUtil.trim(line.substring("data:".length()));
                if (StrUtil.equals(payload, "[DONE]")) {
                    continue;
                }
                JSONObject chunk = tryParseObject(payload);
                if (chunk == null) {
                    continue;
                }
                JSONObject delta = extractDelta(chunk);
                if (delta == null) {
                    continue;
                }
                String content = delta.getString("content");
                if (StrUtil.isNotEmpty(content)) {
                    writeAndFlush(outputStream, content);
                }
            }
        }
    }

    /**
     * 语音合成，返回音频字节（默认 wav）。
     * <p>
     * 文档：{@code POST /v1/tools/tts}，响应体直接是音频流，不是 URL。
     */
    @SneakyThrows
    public byte[] tts(@NonNull String text, @NonNull String voiceId) {
        assertApiKey();

        JSONObject body = new JSONObject();
        body.put("text", text);
        body.put("voice_id", voiceId);
        body.put("format", "wav");

        Request request = new Request.Builder().url(ttsUrl())
            .post(RequestBody.create(JSON.toJSONString(body), JSON_MEDIA))
            .addHeader("Authorization", "Bearer " + apiKey)
            .build();

        try (Response response = client.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                String err = response.body() == null ? StrUtil.EMPTY : response.body().string();
                throw new IOException("DeepSeek TTS 调用失败: HTTP " + response.code() + " " + err);
            }
            assert response.body() != null;
            return response.body().bytes();
        }
    }

    private void assertApiKey() {
        if (StrUtil.isBlank(apiKey)) {
            throw new IllegalStateException("未配置 deepseek.key，无法调用 AI 接口");
        }
    }

    /**
     * 组装请求体。注意 fastjson2 的 {@code JSONObject.put()} 返回的是旧值（Map 契约）而不是 this，
     * 不能用链式写法，必须逐条 put。
     */
    private static JSONObject buildBody(String model, Object messages, boolean stream, boolean jsonMode) {
        JSONObject body = new JSONObject();
        body.put("model", model);
        body.put("messages", messages);
        body.put("stream", stream);

        // 思考模式默认开启，短任务必须显式关掉，否则变慢变贵、流式接口长时间无输出
        JSONObject thinking = new JSONObject();
        thinking.put("type", "disabled");
        body.put("thinking", thinking);

        if (jsonMode) {
            JSONObject responseFormat = new JSONObject();
            responseFormat.put("type", "json_object");
            body.put("response_format", responseFormat);
        }
        return body;
    }

    /** 解析失败返回 null，用于容错判断一段文本是不是 JSON 对象。 */
    private static JSONObject tryParseObject(String text) {
        if (StrUtil.isBlank(text) || !StrUtil.startWith(text, '{')) {
            return null;
        }
        try {
            return JSON.parseObject(text);
        } catch (Exception e) {
            return null;
        }
    }

    private static JSONObject extractMessage(String responseBody) {
        JSONArray choices = JSON.parseObject(responseBody).getJSONArray("choices");
        if (CollUtil.isEmpty(choices)) {
            return null;
        }
        return choices.getJSONObject(0).getJSONObject("message");
    }

    private static JSONObject extractDelta(JSONObject chunk) {
        JSONArray choices = chunk.getJSONArray("choices");
        if (CollUtil.isEmpty(choices)) {
            return null;
        }
        return choices.getJSONObject(0).getJSONObject("delta");
    }

    private static void writeAndFlush(OutputStream outputStream, String text) throws IOException {
        outputStream.write(text.getBytes());
        outputStream.flush();
    }

}
