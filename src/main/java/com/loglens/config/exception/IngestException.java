package com.loglens.config.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public final class IngestException extends RuntimeException {
    private final HttpStatus status;
    private final String code;
    private final int retryAfterSeconds;

    public IngestException(HttpStatus status, String code, String message) {
        this(status, code, message, 0);
    }

    public IngestException(HttpStatus status, String code, String message, int retryAfterSeconds) {
        super(message);
        this.status = status;
        this.code = code;
        this.retryAfterSeconds = Math.max(0, retryAfterSeconds);
    }

    public static IngestException invalid(String message) {
        return new IngestException(HttpStatus.BAD_REQUEST, "INVALID_MESSAGE", message);
    }
}
