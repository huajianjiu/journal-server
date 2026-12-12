package com.uuorb.journal.util;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.uuorb.journal.model.llm.ChatMessage;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DeepSeekUtilsTest {

    @Test
    void plainTextChatDisablesThinkingAndDoesNotUseJsonMode() throws Exception {
        AtomicReference<String> requestBody = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/chat/completions", exchange -> {
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] response = """
                {"choices":[{"message":{"role":"assistant","content":"你好"}}]}
                """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();

        try {
            DeepSeekUtils utils = new DeepSeekUtils();
            ReflectionTestUtils.setField(
                utils, "baseUrl", "http://127.0.0.1:" + server.getAddress().getPort()
            );
            ReflectionTestUtils.setField(utils, "apiKey", "test-key");

            utils.chat(
                "deepseek-flash",
                List.of(new ChatMessage("user", "你好")),
                false
            );

            JSONObject body = JSON.parseObject(requestBody.get());
            assertFalse(body.getBooleanValue("stream"));
            assertEquals("disabled", body.getJSONObject("thinking").getString("type"));
            assertFalse(body.containsKey("response_format"));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void chatVisionUsesMultimodalJsonRequestWithoutChangingTextChatContract() throws Exception {
        AtomicReference<String> requestBody = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/chat/completions", exchange -> {
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] response = """
                {"choices":[{"message":{"role":"assistant","content":"{\\"ok\\":true}"}}]}
                """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();

        try {
            DeepSeekUtils utils = new DeepSeekUtils();
            ReflectionTestUtils.setField(
                utils, "baseUrl", "http://127.0.0.1:" + server.getAddress().getPort()
            );
            ReflectionTestUtils.setField(utils, "apiKey", "test-key");

            utils.chatVision(
                "deepseek-flash",
                "只输出 JSON",
                new byte[]{1, 2, 3},
                "image/jpeg"
            );

            JSONObject body = JSON.parseObject(requestBody.get());
            assertEquals("deepseek-flash", body.getString("model"));
            assertFalse(body.getBooleanValue("stream"));
            assertEquals("disabled", body.getJSONObject("thinking").getString("type"));
            assertEquals("json_object", body.getJSONObject("response_format").getString("type"));

            JSONArray messages = body.getJSONArray("messages");
            JSONArray content = messages.getJSONObject(1).getJSONArray("content");
            assertEquals("text", content.getJSONObject(0).getString("type"));
            assertEquals("image_url", content.getJSONObject(1).getString("type"));
            assertEquals(
                "data:image/jpeg;base64,AQID",
                content.getJSONObject(1).getJSONObject("image_url").getString("url")
            );
            assertEquals(
                "high",
                content.getJSONObject(1).getJSONObject("image_url").getString("detail")
            );
            assertTrue(requestBody.get().contains("\"response_format\""));
        } finally {
            server.stop(0);
        }
    }
}
