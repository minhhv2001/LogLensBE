package com.loglens.config.application;

import com.loglens.config.exception.ApiError;
import com.loglens.config.exception.IngestException;
import lombok.extern.log4j.Log4j2;
import org.springframework.dao.DataAccessException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.TransactionException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import javax.persistence.PersistenceException;
import javax.validation.ConstraintViolationException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
@Log4j2
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException exception,
            HttpHeaders headers, HttpStatus status, WebRequest request) {
        Map<String, String> errors = new LinkedHashMap<>();
        for (FieldError field : exception.getBindingResult().getFieldErrors())
            if (!errors.containsKey(field.getField())) errors.put(field.getField(), field.getDefaultMessage());
        return handleExceptionInternal(exception,
                new ApiError(status.value(), status.getReasonPhrase(), "Dữ liệu đầu vào không hợp lệ", getPath(request),
                        errors, "VALIDATION_ERROR"), headers, status, request);
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception exception, Object body, HttpHeaders headers,
            HttpStatus status, WebRequest request) {
        ApiError result = body instanceof ApiError ? (ApiError) body : new ApiError(status.value(),
                status.getReasonPhrase(), status.getReasonPhrase(), getPath(request),
                Collections.<String, String>emptyMap(),
                status.is5xxServerError() ? "INTERNAL_ERROR" : "REQUEST_REJECTED");
        record(exception, status, result.getCode(), request);
        return new ResponseEntity<Object>(result, headers, status);
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException exception,
            HttpHeaders headers, HttpStatus status, WebRequest request) {
        return handleExceptionInternal(exception,
                new ApiError(400, "Bad Request", "JSON không hợp lệ hoặc sai kiểu dữ liệu", getPath(request),
                        Collections.<String, String>emptyMap(), "INVALID_JSON"), headers, HttpStatus.BAD_REQUEST,
                request);
    }

    @ExceptionHandler(IngestException.class)
    public ResponseEntity<Object> handleIngest(IngestException exception, WebRequest request) {
        HttpStatus status = exception.getStatus();
        record(exception, status, exception.getCode(), request);
        ResponseEntity.BodyBuilder response = ResponseEntity.status(status);
        if (status == HttpStatus.TOO_MANY_REQUESTS) response.header(HttpHeaders.RETRY_AFTER,
                exception.getRetryAfterSeconds() > 0 ? String.valueOf(
                        exception.getRetryAfterSeconds()) : "INGEST_RATE_LIMIT".equals(
                        exception.getCode()) ? "2" : "60");
        return response.body(
                new ApiError(status.value(), status.getReasonPhrase(), exception.getMessage(), getPath(request),
                        Collections.<String, String>emptyMap(), exception.getCode()));
    }

    @ExceptionHandler({DataAccessException.class, TransactionException.class, PersistenceException.class})
    public ResponseEntity<Object> handleStorage(RuntimeException exception, WebRequest request) {
        boolean reading = "GET".equals(((ServletWebRequest) request).getRequest().getMethod());
        String path = getPath(request), code = reading ? "READ_UNAVAILABLE" : "STORAGE_UNAVAILABLE";
        String message = reading ? "Chưa đọc được dữ liệu từ server. Vui lòng thử lại sau."
                : path.contains("/notifications") ? "Chưa xác nhận cập nhật thông báo. Có thể thử lại thao tác này."
                : path.contains("/auth/") ||
                path.endsWith("/developers") ? "Chưa xác nhận thao tác tài khoản. Vui lòng thử lại sau."
                : path.contains("/incidents/") ? "Chưa xác nhận cập nhật sự cố. Vui lòng tải lại chi tiết rồi thử lại."
                : path.contains("/devices") ? "Chưa xác nhận đăng ký thiết bị. Vui lòng thử lại."
                : "Chưa xác nhận lưu log. Thử gửi lại cùng eventId và nội dung; không tạo eventId mới cho lần gửi lại.";
        record(exception, HttpStatus.SERVICE_UNAVAILABLE, code, request);
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(new ApiError(503, "Service Unavailable", message, path, Collections.<String, String>emptyMap(),
                        code));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<Object> handleConstraint(ConstraintViolationException exception,
            WebRequest request) {
        record(exception, HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", request);
        return ResponseEntity.badRequest()
                .body(new ApiError(400, "Bad Request", "Dữ liệu đầu vào không hợp lệ", getPath(request),
                        Collections.<String, String>emptyMap(), "VALIDATION_ERROR"));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Object> handleImageSize(
            MaxUploadSizeExceededException exception, WebRequest request) {
        record(exception, HttpStatus.PAYLOAD_TOO_LARGE, "IMAGE_TOO_LARGE", request);
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
                .body(new ApiError(413, "Payload Too Large", "Ảnh vượt giới hạn cho phép. Chọn ảnh nhỏ hơn.",
                        getPath(request), Collections.<String, String>emptyMap(), "IMAGE_TOO_LARGE"));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Object> handleUnexpected(Exception exception, WebRequest request) {
        record(exception, HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", request);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ApiError(500, "Internal Server Error", "Server gặp lỗi xử lý. Vui lòng thử lại sau.",
                        getPath(request), Collections.<String, String>emptyMap(), "INTERNAL_ERROR"));
    }

    private void record(Exception exception, HttpStatus status, String code, WebRequest request) {
        if (status.is5xxServerError()) log.error("API_FAILED status={} code={}", status.value(), code, exception);
        else log.warn("API_REJECTED status={} code={} exceptionType={}", status.value(), code,
                exception.getClass().getSimpleName());
    }

    private String getPath(WebRequest request) {
        return ((ServletWebRequest) request).getRequest().getRequestURI();
    }
}
