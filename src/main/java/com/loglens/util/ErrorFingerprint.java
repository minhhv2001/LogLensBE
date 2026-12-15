package com.loglens.util;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.loglens.oracle.entity.LlErrorLog;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.regex.Pattern;

/**
 * Stable bug signature, separate from the exact full-payload KEY_HASH used for network retries.
 */
public final class ErrorFingerprint {
    private ErrorFingerprint() {
    }

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Pattern HEADER = Pattern.compile(
            "^(?:Caused by: |Suppressed: |Exception in thread \"[^\"]*\" )?([A-Za-z_$][A-Za-z0-9_$.]*(?:Exception|Error|Throwable))(?::.*)?$");
    private static final Pattern FRAME = Pattern.compile("^at [A-Za-z0-9_$./]+\\.[^\\s(]+\\([^)]*\\)$");

    public static String of(String project, LlErrorLog log) {
        ArrayNode values = MAPPER.createArrayNode();
        values.add("loglens-fingerprint-v1");
        values.add(project);
        values.add(log.getEnvironment());
        values.add(log.getVersionRelease());
        values.add(log.getNameFunction());
        values.add(log.getTypeException());
        values.add(log.getTypeRootException());
        values.add(log.getNameClass());
        values.add(log.getNameMethod());
        values.add(log.getNameFile());
        values.add(log.getLineNumber());
        boolean located = log.getNameClass() != null && !log.getNameClass().isEmpty();
        int frames = 0, headers = 0;
        if (located) {
            for (String raw : log.getLogException().split("\n")) {
                String line = raw.trim();
                if (HEADER.matcher(line).matches()) {
                    values.add(normalize(line));
                    headers++;
                } else if (frames < 24 && FRAME.matcher(line).matches()) {
                    values.add(line);
                    frames++;
                }
            }
            if (headers == 0) values.add(normalize(log.getMessageException()));
        } else values.add(
                log.getLogException()); // Unknown formats stay conservative: never merge unrelated text by type alone.
        return sha256(values.toString());
    }

    private static String normalize(String value) {
        if (value == null) return "";
        return value.replaceAll("(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}", "<uuid>")
                .replaceAll("(?i)0x[0-9a-f]+", "<hex>")
                .replaceAll("[0-9]{4}-[0-9]{2}-[0-9]{2}[T ][0-9:.+Z-]+", "<time>")
                .replaceAll("(?i)(requestId|traceId|transactionId|correlationId)\\s*[=:]\\s*[^ ,;]+", "$1=<id>")
                .replaceAll("(?<![A-Za-z0-9_$])[0-9]+(?:\\.[0-9]+)?(?![A-Za-z0-9_$])", "<n>");
    }

    private static String sha256(String value) {
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder(64);
            for (byte b : bytes)
                out.append(Character.forDigit((b >>> 4) & 15, 16)).append(Character.forDigit(b & 15, 16));
            return out.toString();
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
