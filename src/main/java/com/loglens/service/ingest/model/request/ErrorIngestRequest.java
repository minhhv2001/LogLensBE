package com.loglens.service.ingest.model.request;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.Getter;
import lombok.Setter;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Email;
import javax.validation.constraints.Size;

/**
 * One exception occurrence. Retry with the same eventId and unchanged content.
 */
@Getter
@Setter
public class ErrorIngestRequest {
    @NotBlank(message = "eventId là bắt buộc")
    @Size(max = 255, message = "eventId tối đa 255 ký tự")
    private String eventId;

    @NotBlank(message = "project là bắt buộc")
    @Size(max = 50, message = "project tối đa 50 ký tự")
    private String project;

    @NotBlank(message = "environment là bắt buộc")
    @Size(max = 50, message = "environment tối đa 50 ký tự")
    private String environment;

    @NotBlank(message = "occurredAt phải có ngày giờ kèm múi giờ")
    @Size(max = 64, message = "occurredAt không hợp lệ")
    private String occurredAt;

    @NotBlank(message = "stackTrace là bắt buộc")
    @Size(max = 1000000, message = "stackTrace tối đa 1.000.000 ký tự, không tự cắt log")
    private String stackTrace;

    @Size(max = 500, message = "functionName tối đa 500 ký tự")
    private String functionName;
    @Size(max = 500, message = "codeAuthor tối đa 500 ký tự")
    private String codeAuthor;
    @Email(message = "codeAuthorEmail phải là email hợp lệ")
    @Size(max = 254, message = "codeAuthorEmail tối đa 254 ký tự")
    private String codeAuthorEmail;
    @Size(max = 1000000, message = "message tối đa 1.000.000 ký tự")
    private String message;
    @Size(max = 255, message = "host tối đa 255 ký tự")
    private String host;
    @Size(max = 100, message = "release tối đa 100 ký tự")
    private String release;
    @Size(max = 255, message = "traceId tối đa 255 ký tự")
    private String traceId;
    @Size(max = 1000, message = "requestPath tối đa 1000 ký tự")
    private String requestPath;
    private ObjectNode context;

    @JsonAnySetter
    public void rejectUnknownField(String name, Object value) {
        throw new IllegalArgumentException("JSON chứa trường không được hỗ trợ");
    }
}
