package com.loglens.service.app.model.response;

public class EchoResponse {

    private final String application;
    private final String message;
    private final String timestamp;

    public EchoResponse(String application, String message, String timestamp) {
        this.application = application;
        this.message = message;
        this.timestamp = timestamp;
    }

    public String getApplication() {
        return application;
    }

    public String getMessage() {
        return message;
    }

    public String getTimestamp() {
        return timestamp;
    }
}
