package com.loglens.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public final class IngestException extends RuntimeException {
    private final HttpStatus status;
    private final String code;
    public IngestException(HttpStatus status, String code, String message) {
        super(message); this.status = status; this.code = code;
    }
    public static IngestException invalid(String message) {
        return new IngestException(HttpStatus.BAD_REQUEST, "INVALID_MESSAGE", message);
    }
}
