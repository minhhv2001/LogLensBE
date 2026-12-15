package com.loglens.client.http;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.loglens.client.model.ProcessingFailure;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.util.Map;

/**
 * Bounded, non-redirecting HTTP. Error response content is never included in exceptions or logs.
 */
@Component
@Log4j2
public class JsonHttpTransport {
    public static final class Response {
        public final int status, retryAfterSeconds;
        public final JsonNode json;

        public Response(int status, int retryAfterSeconds, JsonNode json) {
            this.status = status;
            this.retryAfterSeconds = retryAfterSeconds;
            this.json = json;
        }
    }

    private final ObjectMapper mapper;

    public JsonHttpTransport(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    public Response post(URI uri, Map<String, String> headers, JsonNode body, int connectTimeoutMs, int readTimeoutMs) {
        HttpURLConnection connection = null;
        long started = System.nanoTime();
        int responseStatus = -1;
        String errorCode = null;
        Throwable transportFailure = null;
        try {
            connection = (HttpURLConnection) uri.toURL().openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(connectTimeoutMs);
            connection.setReadTimeout(readTimeoutMs);
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            connection.setRequestProperty("Accept", "application/json");
            for (Map.Entry<String, String> header : headers.entrySet())
                connection.setRequestProperty(header.getKey(), header.getValue());
            byte[] payload = mapper.writeValueAsBytes(body);
            connection.setFixedLengthStreamingMode(payload.length);
            try (OutputStream out = connection.getOutputStream()) {
                out.write(payload);
            }
            int status = connection.getResponseCode(), retry = 0;
            responseStatus = status;
            try {
                retry = Math.min(3600, Math.max(0, Integer.parseInt(connection.getHeaderField("Retry-After"))));
            } catch (NumberFormatException ignored) {
            }
            InputStream source = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
            JsonNode json = NullNode.getInstance();
            if (source != null)
                try (InputStream in = source; ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
                    byte[] buffer = new byte[4096];
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        if (read > 262144 - bytes.size()) throw new ProcessingFailure("PROVIDER_RESPONSE_TOO_LARGE");
                        bytes.write(buffer, 0, read);
                    }
                    try {
                        JsonNode parsed = mapper.readTree(bytes.toByteArray());
                        if (parsed != null) json = parsed;
                    } catch (IOException invalid) {
                        if (status >= 200 && status < 300) throw new ProcessingFailure("PROVIDER_INVALID_JSON");
                    }
                }
            return new Response(status, retry, json);
        } catch (ProcessingFailure failure) {
            errorCode = failure.getMessage();
            transportFailure = failure;
            throw failure;
        } catch (IOException failure) {
            errorCode = "PROVIDER_NETWORK_ERROR";
            transportFailure = failure;
            throw new ProcessingFailure("PROVIDER_NETWORK_ERROR");
        } finally {
            if (connection != null) connection.disconnect();
            if (errorCode != null || responseStatus < 200 || responseStatus >= 300)
                log.warn("PROVIDER_HTTP host={} status={} durationMs={} code={}", uri.getHost(), responseStatus,
                        (System.nanoTime() - started) / 1000000, errorCode, transportFailure);
            else log.info("PROVIDER_HTTP host={} status={} durationMs={}", uri.getHost(), responseStatus,
                    (System.nanoTime() - started) / 1000000);
        }
    }
}
