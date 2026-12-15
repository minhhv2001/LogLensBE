package com.loglens;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.loglens.client.http.JsonHttpTransport;
import com.loglens.client.model.ProcessingFailure;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.*;

/**
 * Real loopback HTTP only; never contacts an external provider or database.
 */
class JsonHttpTransportTest {
    private HttpServer server;
    private String base;
    private final ObjectMapper mapper = new ObjectMapper();
    private final JsonHttpTransport http = new JsonHttpTransport(mapper);

    @BeforeEach
    void setup() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        base = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void close() {
        server.stop(0);
    }

    @Test
    void postsUtf8JsonAndHeadersWithoutChangingThePayload() throws Exception {
        AtomicReference<String> body = new AtomicReference<>(), header = new AtomicReference<>();
        server.createContext("/json", exchange -> {
            try {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] buffer = new byte[1024];
                int n;
                while ((n = exchange.getRequestBody().read(buffer)) != -1) bytes.write(buffer, 0, n);
                body.set(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
                header.set(exchange.getRequestHeaders().getFirst("x-goog-api-key"));
                byte[] response = "{\"status\":\"ok\"}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, response.length);
                exchange.getResponseBody().write(response);
            } finally {
                exchange.close();
            }
        });
        server.start();
        JsonHttpTransport.Response response = http.post(URI.create(base + "/json"),
                Collections.singletonMap("x-goog-api-key", "fixture-only-key"),
                mapper.createObjectNode().put("message", "Lỗi hồ sơ nhân viên"), 1000, 2000);
        assertThat(response.status).isEqualTo(200);
        assertThat(response.json.path("status").asText()).isEqualTo("ok");
        assertThat(mapper.readTree(body.get()).path("message").asText()).isEqualTo("Lỗi hồ sơ nhân viên");
        assertThat(header.get()).isEqualTo("fixture-only-key");
    }

    @Test
    void redirectsNeverForwardCredentialsToAnotherEndpoint() {
        AtomicInteger followed = new AtomicInteger();
        server.createContext("/redirect", exchange -> {
            exchange.getResponseHeaders().add("Location", base + "/target");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        server.createContext("/target", exchange -> {
            followed.incrementAndGet();
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();
        JsonHttpTransport.Response response = http.post(URI.create(base + "/redirect"),
                Collections.singletonMap("Authorization", "Bearer fixture-only-token"), mapper.createObjectNode(), 1000,
                2000);
        assertThat(response.status).isEqualTo(302);
        assertThat(followed.get()).isZero();
    }

    @Test
    void quotaHtmlPreservesHttpStatusAndRetryAfterWithoutEchoingBody() {
        server.createContext("/quota", exchange -> {
            byte[] body = "<html>private provider details</html>".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Retry-After", "120");
            exchange.sendResponseHeaders(429, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        JsonHttpTransport.Response response = http.post(URI.create(base + "/quota"), Collections.emptyMap(),
                mapper.createObjectNode(), 1000, 2000);
        assertThat(response.status).isEqualTo(429);
        assertThat(response.retryAfterSeconds).isEqualTo(120);
        assertThat(response.json.isNull()).isTrue();
    }

    @Test
    void oversizedProviderResponseIsBoundedAndNotReturnedAsSuccess() {
        server.createContext("/large", exchange -> {
            byte[] body = new byte[262145];
            exchange.sendResponseHeaders(200, body.length);
            try {
                exchange.getResponseBody().write(body);
            } finally {
                exchange.close();
            }
        });
        server.start();
        assertThatThrownBy(
                () -> http.post(URI.create(base + "/large"), Collections.emptyMap(), mapper.createObjectNode(), 1000,
                        2000)).isInstanceOfSatisfying(ProcessingFailure.class,
                e -> assertThat(e.getMessage()).isEqualTo("PROVIDER_RESPONSE_TOO_LARGE"));
    }
}
