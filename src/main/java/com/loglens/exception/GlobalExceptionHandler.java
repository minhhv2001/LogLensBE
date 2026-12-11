package com.loglens.exception;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException exception, HttpHeaders headers,
            HttpStatus status, WebRequest request) {
        Map<String, String> errors = new LinkedHashMap<String, String>();
        for (FieldError field : exception.getBindingResult().getFieldErrors()) {
            if (!errors.containsKey(field.getField())) {
                errors.put(field.getField(), field.getDefaultMessage());
            }
        }
        ApiError body = new ApiError(status.value(), status.getReasonPhrase(),
                "Dữ liệu đầu vào không hợp lệ", getPath(request), errors);
        return handleExceptionInternal(exception, body, headers, status, request);
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception exception, Object body, HttpHeaders headers,
            HttpStatus status, WebRequest request) {
        Object responseBody = body instanceof ApiError ? body : new ApiError(
                status.value(), status.getReasonPhrase(), status.getReasonPhrase(),
                getPath(request), Collections.<String, String>emptyMap());
        return new ResponseEntity<Object>(responseBody, headers, status);
    }

    private String getPath(WebRequest request) {
        return ((ServletWebRequest) request).getRequest().getRequestURI();
    }
}
