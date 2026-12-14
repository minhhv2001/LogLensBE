package com.loglens.exception;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.TransactionException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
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

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException exception,
            HttpHeaders headers, HttpStatus status, WebRequest request) {
        ApiError body = new ApiError(400, "Bad Request", "JSON không hợp lệ hoặc sai kiểu dữ liệu", getPath(request),
                Collections.<String,String>emptyMap(), "INVALID_JSON");
        return handleExceptionInternal(exception, body, headers, HttpStatus.BAD_REQUEST, request);
    }

    @ExceptionHandler(IngestException.class)
    public ResponseEntity<Object> handleIngest(IngestException exception, WebRequest request) {
        HttpStatus status = exception.getStatus();
        ResponseEntity.BodyBuilder response=ResponseEntity.status(status);
        if(status==HttpStatus.TOO_MANY_REQUESTS)response.header(HttpHeaders.RETRY_AFTER,"INGEST_RATE_LIMIT".equals(exception.getCode())?"2":"60");
        return response.body(new ApiError(status.value(), status.getReasonPhrase(),
                exception.getMessage(), getPath(request), Collections.<String,String>emptyMap(), exception.getCode()));
    }

    @ExceptionHandler({DataAccessException.class, TransactionException.class})
    public ResponseEntity<Object> handleStorage(RuntimeException exception, WebRequest request) {
        boolean reading="GET".equals(((ServletWebRequest)request).getRequest().getMethod());
        boolean notification=getPath(request).contains("/notifications");
        boolean incident=getPath(request).contains("/incidents/");
        boolean device=getPath(request).contains("/devices");
        boolean account=getPath(request).contains("/auth/")||getPath(request).endsWith("/developers");
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(new ApiError(503, "Service Unavailable",
                reading ? "Chưa đọc được dữ liệu từ server. Vui lòng thử lại sau." : notification ? "Chưa xác nhận cập nhật thông báo. Có thể thử lại thao tác này." : account ? "Chưa xác nhận thao tác tài khoản. Vui lòng thử lại sau." : incident ? "Chưa xác nhận cập nhật sự cố. Vui lòng tải lại chi tiết rồi thử lại." : device ? "Chưa xác nhận đăng ký thiết bị. Vui lòng thử lại." : "Chưa xác nhận lưu log. Thử gửi lại cùng eventId và nội dung; không tạo eventId mới cho lần gửi lại.",
                getPath(request), Collections.<String,String>emptyMap(), reading ? "READ_UNAVAILABLE" : "STORAGE_UNAVAILABLE"));
    }

    private String getPath(WebRequest request) {
        return ((ServletWebRequest) request).getRequest().getRequestURI();
    }
}
