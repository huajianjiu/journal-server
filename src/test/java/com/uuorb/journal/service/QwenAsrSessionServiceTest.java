package com.uuorb.journal.service;

import com.sun.net.httpserver.HttpServer;
import com.uuorb.journal.controller.vo.QwenAsrSessionVO;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class QwenAsrSessionServiceTest {

    @Test
    void createsTemporaryTokenWithPermanentApiKey() throws Exception {
        AtomicReference<String> authorization = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/tokens", exchange -> {
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            byte[] response = """
                {"token":"st-temp","expires_at":1799999999}
                """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();

        try {
            QwenAsrSessionService service = new QwenAsrSessionService();
            ReflectionTestUtils.setField(service, "apiKey", "sk-test");
            ReflectionTestUtils.setField(service, "workspaceId", "workspace");
            ReflectionTestUtils.setField(
                service,
                "tokenEndpoint",
                "http://127.0.0.1:" + server.getAddress().getPort()
                    + "/api/v1/tokens?expire_in_seconds=120"
            );
            ReflectionTestUtils.setField(
                service,
                "wsUrl",
                "wss://workspace.example/realtime"
            );

            QwenAsrSessionVO session = service.createSession();

            assertEquals("Bearer sk-test", authorization.get());
            assertEquals("st-temp", session.getToken());
            assertEquals(1799999999L, session.getExpiresAt());
            assertEquals("workspace", session.getWorkspaceId());
            assertEquals("wss://workspace.example/realtime", session.getWsUrl());
            assertEquals("qwen3-asr-flash-realtime", session.getModel());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void rejectsMissingConfiguration() {
        QwenAsrSessionService service = new QwenAsrSessionService();

        assertThrows(IllegalStateException.class, service::createSession);
    }
}
