package com.loglens.service.app.model.response;

public class AppInfoResponse {

    private final String application;
    private final String version;
    private final String javaVersion;
    private final String message;
    private final String timestamp;

    public AppInfoResponse(String application, String version, String javaVersion,
            String message, String timestamp) {
        this.application = application;
        this.version = version;
        this.javaVersion = javaVersion;
        this.message = message;
        this.timestamp = timestamp;
    }

    public String getApplication() {
        return application;
    }

    public String getVersion() {
        return version;
    }

    public String getJavaVersion() {
        return javaVersion;
    }

    public String getMessage() {
        return message;
    }

    public String getTimestamp() {
        return timestamp;
    }
}
