package com.loglens.util;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Best-effort masking of common credentials. Producers must also redact business-sensitive data.
 */
public final class LogRedactor {
    private static final Pattern AUTH = Pattern.compile("(?i)\\b(Bearer|Basic)\\s+[A-Za-z0-9._~+/=-]+");
    private static final Pattern CREDENTIAL_URL = Pattern.compile("(?i)([a-z][a-z0-9+.-]*://)[^\\s/@]+:[^\\s/@]+@");
    private static final Pattern ORACLE_CREDENTIALS = Pattern.compile("(?i)(jdbc:oracle:thin:)[^\\s/@]+/[^\\s@]+@");
    private static final Pattern SECRET = Pattern.compile(
            "(?i)([\"']?(?:password|passwd|pwd|access[_-]?token|refresh[_-]?token|token|api[_-]?key|client[_-]?secret|secret|authorization|otp|otp[_-]?code|verification[_-]?code|reset[_-]?code|assertion|private[_-]?key)[\"']?\\s*[:=]\\s*)(\"[^\"\\r\\n]*\"|'[^'\\r\\n]*'|[^\\s,;&}\\]\"]+)");
    private static final Pattern COOKIE = Pattern.compile("(?im)^((?:set-cookie|cookie)\\s*:\\s*).+$");
    private static final Pattern EMAIL = Pattern.compile("(?i)\\b[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}\\b");
    private static final Pattern PRIVATE_KEY = Pattern.compile(
            "-----BEGIN (?:RSA |EC |ENCRYPTED )?PRIVATE KEY-----[\\s\\S]*?-----END (?:RSA |EC |ENCRYPTED )?PRIVATE KEY-----");

    private LogRedactor() {
    }

    public static String redact(String value) {
        if (value == null) return null;
        String result = PRIVATE_KEY.matcher(value).replaceAll("[PRIVATE KEY REDACTED]");
        result = AUTH.matcher(result).replaceAll("$1 [REDACTED]");
        result = CREDENTIAL_URL.matcher(result).replaceAll("$1[REDACTED]@");
        result = ORACLE_CREDENTIALS.matcher(result).replaceAll("$1[REDACTED]@");
        result = SECRET.matcher(result).replaceAll("$1[REDACTED]");
        result = COOKIE.matcher(result).replaceAll("$1[REDACTED]");
        return EMAIL.matcher(result).replaceAll("[EMAIL]");
    }

    public static boolean sensitiveKey(String key) {
        return key.replaceAll("[^A-Za-z0-9]", "").toLowerCase(Locale.ROOT)
                .matches(
                        ".*(password|passwd|pwd|token|secret|apikey|authorization|cookie|credential|privatekey|otp|otpcode|verificationcode|resetcode|assertion)$");
    }
}
