package com.loglens.exception;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public class ApiError {

    private final String timestamp = Instant.now().toString();
    private final int status;
    private final String error;
    private final String message;
    private final String path;
    private final String code;
    private final Map<String, String> fieldErrors;

    public ApiError(int status, String error, String message, String path,
                    Map<String, String> fieldErrors) {
        this(status, error, message, path, fieldErrors, null);
    }

    public ApiError(int status, String error, String message, String path,
                    Map<String, String> fieldErrors, String code) {
        this.code = code;
        this.status = status;
        this.error = error;
        this.message = message;
        this.path = path;
        this.fieldErrors = Collections.unmodifiableMap(new LinkedHashMap<String, String>(fieldErrors));
    }

    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    public String getCode() { return code; }

    public String getTimestamp() {
        return timestamp;
    }

    public int getStatus() {
        return status;
    }

    public String getError() {
        return error;
    }

    public String getMessage() {
        return message;
    }

    public String getPath() {
        return path;
    }

    public Map<String, String> getFieldErrors() {
        return fieldErrors;
    }
}
