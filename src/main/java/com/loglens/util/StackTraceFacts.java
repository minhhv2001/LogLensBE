package com.loglens.util;

import lombok.Getter;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Source facts only; no AI diagnosis or severity is invented while accepting a log.
 */
@Getter
public final class StackTraceFacts {
    private static final Pattern HEADER = Pattern.compile(
            "^(?:Exception in thread \"[^\"]*\" )?([A-Za-z_$][A-Za-z0-9_$.]*)(?::\\s*(.*))?$");
    private static final Pattern FRAME = Pattern.compile(
            "^\\s*at (?:[^\\s/]+/)?([A-Za-z0-9_$.]+)\\.([^\\s(]+)\\(([^():]*)(?::([0-9]+))?\\).*$");
    private String exceptionType;

    private String rootExceptionType;

    private String message;

    private String className;

    private String methodName;

    private String fileName;
    private Long lineNumber;

    public static StackTraceFacts parse(String stack) {
        StackTraceFacts facts = new StackTraceFacts();
        boolean needFrame = true, suppressed = false;
        try (BufferedReader reader = new BufferedReader(new StringReader(stack))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.trim().startsWith("Suppressed:")) suppressed = true;
                boolean cause = line.startsWith("Caused by: ");
                Matcher header = HEADER.matcher(cause ? line.substring(11) : line);
                if (header.matches() && (header.group(1).contains(".") ||
                        header.group(1).matches(".*(?:Exception|Error|Throwable)$"))) {
                    String type = limited(header.group(1));
                    if (facts.exceptionType == null) {
                        facts.exceptionType = type;
                        facts.message = header.group(2);
                    }
                    if (cause || facts.rootExceptionType == null) {
                        facts.rootExceptionType = type;
                        facts.className = facts.methodName = facts.fileName = null;
                        facts.lineNumber = null;
                        needFrame = true;
                        suppressed = false;
                    }
                }
                Matcher frame = FRAME.matcher(line);
                if (!suppressed && frame.matches() &&
                        (needFrame || framework(facts.className) && !framework(frame.group(1)))) {
                    facts.className = limited(frame.group(1));
                    facts.methodName = limited(frame.group(2));
                    String file = frame.group(3);
                    facts.fileName =
                            "Unknown Source".equals(file) || "Native Method".equals(file) ? null : limited(file);
                    if (frame.group(4) != null) {
                        try {
                            long number = Long.parseLong(frame.group(4));
                            if (number <= 99999999999L) facts.lineNumber = number;
                        } catch (
                                NumberFormatException ignored) { /* Keep the full evidence even without a usable source line. */ }
                    }
                    needFrame = false;
                }
            }
        } catch (IOException impossible) {
            throw new IllegalStateException(impossible);
        }
        return facts;
    }

    private static boolean framework(String name) {
        return name == null || name.startsWith("java.") || name.startsWith("javax.") || name.startsWith("jakarta.") ||
                name.startsWith("jdk.") || name.startsWith("sun.") || name.startsWith("org.springframework.") ||
                name.startsWith("org.hibernate.") || name.startsWith("org.apache.") || name.startsWith("com.zaxxer.") ||
                name.startsWith("oracle.");
    }

    private static String limited(String value) {
        return value != null && value.length() <= 500 ? value : null;
    }
}
