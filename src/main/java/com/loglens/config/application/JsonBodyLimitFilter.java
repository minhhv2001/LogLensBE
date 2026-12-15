package com.loglens.config.application;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.loglens.config.exception.ApiError;
import lombok.extern.log4j.Log4j2;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import javax.servlet.FilterChain;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletRequestWrapper;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.ReadListener;
import javax.servlet.ServletException;
import javax.servlet.ServletInputStream;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStreamReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Locale;

/**
 * Bound JSON bytes before Jackson reads either Content-Length or chunked bodies.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
@Log4j2
public class JsonBodyLimitFilter extends OncePerRequestFilter {
    private final int maximum;
    private final ObjectMapper mapper;

    public JsonBodyLimitFilter(@Value("${loglens.http.max-json-body-bytes:2097152}") int maximum, ObjectMapper mapper) {
        if (maximum < 1) throw new IllegalArgumentException("max-json-body-bytes must be positive");
        this.maximum = maximum;
        this.mapper = mapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String method = request.getMethod(), type = request.getContentType();
        if (!("POST".equals(method) || "PUT".equals(method) || "PATCH".equals(method)) || type == null) return true;
        type = type.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        return !("application/json".equals(type) || type.endsWith("+json"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (request.getContentLengthLong() > maximum) {
            reject(request, response);
            return;
        }
        ByteArrayOutputStream body = new ByteArrayOutputStream(Math.min(maximum, 8192));
        byte[] buffer = new byte[Math.min(maximum + (maximum == Integer.MAX_VALUE ? 0 : 1), 8192)];
        int read;
        ServletInputStream stream = request.getInputStream();
        while ((read = stream.read(buffer)) != -1) {
            if (read > maximum - body.size()) {
                reject(request, response);
                return;
            }
            body.write(buffer, 0, read);
        }
        byte[] bytes = body.toByteArray();
        chain.doFilter(new HttpServletRequestWrapper(request) {
            @Override
            public ServletInputStream getInputStream() {
                ByteArrayInputStream input = new ByteArrayInputStream(bytes);
                return new ServletInputStream() {
                    @Override
                    public int read() {
                        return input.read();
                    }

                    @Override
                    public int read(byte[] b, int offset, int length) {
                        return input.read(b, offset, length);
                    }

                    @Override
                    public boolean isFinished() {
                        return input.available() == 0;
                    }

                    @Override
                    public boolean isReady() {
                        return true;
                    }

                    @Override
                    public void setReadListener(ReadListener listener) {
                        throw new UnsupportedOperationException("Synchronous JSON request");
                    }
                };
            }

            @Override
            public BufferedReader getReader() {
                return new BufferedReader(new InputStreamReader(getInputStream(), StandardCharsets.UTF_8));
            }
        }, response);
    }

    private void reject(HttpServletRequest request, HttpServletResponse response) throws IOException {
        log.warn("API_PAYLOAD_TOO_LARGE maximumBytes={}", maximum);
        response.setStatus(413);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        mapper.writeValue(response.getOutputStream(), new ApiError(413, "Payload Too Large",
                "JSON vượt giới hạn dung lượng; log chưa được nhận, không bị cắt bớt",
                request.getRequestURI(), Collections.<String, String>emptyMap(), "PAYLOAD_TOO_LARGE"));
    }
}
