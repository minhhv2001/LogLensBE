package com.loglens.service.ingest;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.loglens.config.exception.IngestException;
import com.loglens.oracle.entity.LlErrorLog;
import com.loglens.service.ingest.model.request.ErrorIngestRequest;
import com.loglens.util.LogRedactor;
import com.loglens.util.StackTraceFacts;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.format.DateTimeParseException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

@Component
public class ErrorPayloadNormalizer {
    private final ObjectMapper mapper;

    public ErrorPayloadNormalizer(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    public static final class Normalized {
        public final String project;
        public final LlErrorLog log;

        private Normalized(String project, LlErrorLog log) {
            this.project = project;
            this.log = log;
        }
    }

    public Normalized normalize(ErrorIngestRequest input) {
        String project = input.getProject().trim().replaceAll("\\s+", " ").toUpperCase(Locale.ROOT);
        if (!project.matches("[A-Z0-9][A-Z0-9 _.-]{0,49}")) throw IngestException.invalid("Mã dự án không hợp lệ");
        String event = input.getEventId().trim();
        if (!event.matches("[A-Za-z0-9][A-Za-z0-9._:/-]{0,254}"))
            throw IngestException.invalid("eventId chỉ được gồm chữ, số và . _ : / -");
        String environment;
        try {
            environment = LlErrorLog.normalizeEnvironment(input.getEnvironment());
        } catch (IllegalArgumentException error) {
            throw IngestException.invalid("environment phải là TEST, STAGING hoặc PRODUCTION (chấp nhận PRO, PROD)");
        }
        Instant occurred;
        try {
            occurred = OffsetDateTime.parse(input.getOccurredAt()).toInstant().truncatedTo(ChronoUnit.MICROS);
        } catch (DateTimeParseException error) {
            throw IngestException.invalid("occurredAt phải có dạng 2026-12-14T10:30:00+07:00 hoặc UTC kết thúc bằng Z");
        }
        if (occurred.isBefore(Instant.parse("0001-01-01T00:00:00Z")) ||
                occurred.isAfter(Instant.parse("9999-12-31T23:59:59.999999Z")))
            throw IngestException.invalid("occurredAt nằm ngoài khoảng thời gian được hỗ trợ");
        String stack = LogRedactor.redact(input.getStackTrace().replace("\r\n", "\n").replace('\r', '\n'));
        if (stack.length() > 1000000)
            throw IngestException.invalid("Stack trace sau khi che dữ liệu vượt giới hạn; không tự cắt log");
        StackTraceFacts facts = StackTraceFacts.parse(stack);
        LlErrorLog log = new LlErrorLog();
        log.setCodeEvent(event);
        log.setEnvironment(environment);
        log.setOccurredDate(occurred);
        log.setNameFunction(text(input.getFunctionName(), 500));
        log.setNameCodeAuthor(text(input.getCodeAuthor(), 500));
        log.setSourceCodeAuthor(log.getNameCodeAuthor() == null ? "UNKNOWN" : "PRODUCER");
        log.setHostSource(text(input.getHost(), 255));
        log.setVersionRelease(text(input.getRelease(), 100));
        log.setCodeTrace(text(input.getTraceId(), 255));
        log.setUrlRequest(requestPath(input.getRequestPath()));
        log.setLogException(stack);
        log.setTypeException(facts.getExceptionType());
        log.setTypeRootException(facts.getRootExceptionType());
        log.setMessageException(
                input.getMessage() == null || input.getMessage().trim().isEmpty() ? facts.getMessage() : text(
                        input.getMessage(), 1000000));
        log.setNameClass(facts.getClassName());
        log.setNameMethod(facts.getMethodName());
        log.setNameFile(facts.getFileName());
        log.setLineNumber(facts.getLineNumber());
        ObjectNode context = input.getContext() == null ? null : (ObjectNode) sanitize(input.getContext(), 0);
        String authorEmail = CodeAuthorResolver.email(input.getCodeAuthorEmail());
        if (authorEmail == null) authorEmail = CodeAuthorResolver.email(input.getCodeAuthor());
        if (authorEmail != null) {
            if (context == null) context = mapper.createObjectNode();
            context.put("codeAuthorEmail", authorEmail);
            log.setNameCodeAuthor(authorEmail);
            log.setSourceCodeAuthor("GIT_BLAME".equals(context.path("authorSource").asText())
                    ? "GIT_EMAIL" : "PRODUCER_EMAIL");
        } else if (context != null) {
            context.remove("codeAuthorEmail");
        }
        log.setInfoContext(context == null ? null : context.toString());
        log.setStatus(LlErrorLog.STATUS_NEW);
        log.setIsSimulated(0);
        ObjectNode canonical = mapper.createObjectNode();
        canonical.put("eventId", event);
        canonical.put("project", project);
        canonical.put("environment", environment);
        canonical.put("occurredAt", occurred.toString());
        canonical.put("stackTrace", stack);
        canonical.put("functionName", log.getNameFunction());
        canonical.put("codeAuthor", log.getNameCodeAuthor());
        canonical.put("message", log.getMessageException());
        canonical.put("host", log.getHostSource());
        canonical.put("release", log.getVersionRelease());
        canonical.put("traceId", log.getCodeTrace());
        canonical.put("requestPath", log.getUrlRequest());
        canonical.set("context", context);
        log.setKeyHash(sha256(canonical.toString()));
        return new Normalized(project, log);
    }

    private JsonNode sanitize(JsonNode node, int depth) {
        if (depth > 20) throw IngestException.invalid("context lồng nhau quá 20 cấp");
        if (node.isObject()) {
            ObjectNode result = mapper.createObjectNode();
            List<String> keys = new ArrayList<String>();
            node.fieldNames().forEachRemaining(keys::add);
            Collections.sort(keys);
            for (String key : keys) {
                if (LogRedactor.sensitiveKey(key)) result.put(key, "[REDACTED]");
                else result.set(key, sanitize(node.get(key), depth + 1));
            }
            return result;
        }
        if (node.isArray()) {
            ArrayNode result = mapper.createArrayNode();
            Iterator<JsonNode> values = node.elements();
            while (values.hasNext()) result.add(sanitize(values.next(), depth + 1));
            return result;
        }
        return node.isTextual() ? mapper.getNodeFactory()
                .textNode(LogRedactor.redact(node.textValue())) : node.deepCopy();
    }

    private static String text(String value, int maximum) {
        if (value == null || value.trim().isEmpty()) return null;
        String result = LogRedactor.redact(value.trim());
        if (result.length() > maximum)
            throw IngestException.invalid("Thông tin sau chuẩn hóa vượt giới hạn cột dữ liệu");
        return result;
    }

    private static String requestPath(String value) {
        if (value == null || value.trim().isEmpty()) return null;
        try {
            URI uri = URI.create(value.trim());
            String path = uri.getRawPath();
            if (path == null || !path.startsWith("/")) throw new IllegalArgumentException();
            return text(path, 1000);
        } catch (IllegalArgumentException error) {
            throw IngestException.invalid("requestPath phải là đường dẫn hoặc URL hợp lệ");
        }
    }

    private static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder result = new StringBuilder(64);
            for (byte b : digest) {
                result.append(Character.forDigit((b >>> 4) & 15, 16));
                result.append(Character.forDigit(b & 15, 16));
            }
            return result.toString();
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
