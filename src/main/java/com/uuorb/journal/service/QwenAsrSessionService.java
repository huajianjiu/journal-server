package com.uuorb.journal.service;

import cn.hutool.core.util.StrUtil;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.uuorb.journal.controller.vo.QwenAsrSessionVO;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

@Service
public class QwenAsrSessionService {

    private static final String MODEL = "qwen3-asr-flash-realtime";
    private static final int TOKEN_TTL_SECONDS = 120;

    @Value("${dashscope.api-key:}")
    String apiKey;

    @Value("${dashscope.workspace-id:}")
    String workspaceId;

    @Value("${dashscope.token-endpoint:}")
    String tokenEndpoint;

    @Value("${dashscope.ws-url:}")
    String wsUrl;

    private final OkHttpClient client = new OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build();

    public QwenAsrSessionVO createSession() throws IOException {
        if (StrUtil.isBlank(apiKey) || StrUtil.isBlank(workspaceId)) {
            throw new IllegalStateException("未配置 DASHSCOPE_API_KEY 或 WorkspaceId");
        }

        Request request = new Request.Builder()
            .url(resolveTokenEndpoint())
            .post(RequestBody.create(new byte[0]))
            .addHeader("Authorization", "Bearer " + apiKey)
            .build();

        try (Response response = client.newCall(request).execute()) {
            String responseBody = response.body() == null
                ? StrUtil.EMPTY
                : response.body().string();
            if (!response.isSuccessful()) {
                throw new IOException("Qwen ASR Token 请求失败: HTTP " + response.code());
            }
            JSONObject data = JSON.parseObject(responseBody);
            String token = data.getString("token");
            if (StrUtil.isBlank(token)) {
                throw new IOException("Qwen ASR Token 响应缺少 token");
            }
            return QwenAsrSessionVO.builder()
                .token(token)
                .expiresAt(data.getLong("expires_at"))
                .workspaceId(workspaceId)
                .wsUrl(resolveWsUrl())
                .model(MODEL)
                .build();
        }
    }

    private String resolveTokenEndpoint() {
        if (StrUtil.isNotBlank(tokenEndpoint)) {
            return tokenEndpoint;
        }
        return "https://" + workspaceId
            + ".cn-beijing.maas.aliyuncs.com/api/v1/tokens?expire_in_seconds="
            + TOKEN_TTL_SECONDS;
    }

    private String resolveWsUrl() {
        if (StrUtil.isNotBlank(wsUrl)) {
            return wsUrl;
        }
        return "wss://" + workspaceId
            + ".cn-beijing.maas.aliyuncs.com/api-ws/v1/realtime?model=" + MODEL;
    }
}
