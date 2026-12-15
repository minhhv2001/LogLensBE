package com.loglens.service.app.model.request;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Size;

public class EchoRequest {

    @NotBlank(message = "message không được để trống")
    @Size(max = 2000, message = "message tối đa 2000 ký tự")
    private String message;

    public EchoRequest() {
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }
}
