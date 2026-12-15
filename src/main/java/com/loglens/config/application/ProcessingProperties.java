package com.loglens.config.application;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "loglens")
public class ProcessingProperties {
    private Analysis analysis = new Analysis();
    private Push push = new Push();

    @Getter
    @Setter
    public static class Analysis {
        private boolean enabled = false;
        private String apiKey = "";
        private String model = "gemini-3.1-flash-lite";
        private String baseUrl = "https://generativelanguage.googleapis.com/v1beta";
        private int connectTimeoutMs = 10000, readTimeoutMs = 60000, maxInputChars = 30000;
        private int leaseSeconds = 180, retryDelaySeconds = 30, maxOutputTokens = 8192;
    }

    @Getter
    @Setter
    public static class Push {
        private boolean enabled = false;
        private String projectId = "", serviceAccountFile = "";
        private int connectTimeoutMs = 10000, readTimeoutMs = 10000;
        private int leaseSeconds = 180, maxAttempts = 5, retryDelaySeconds = 30;
    }
}
