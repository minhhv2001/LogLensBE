package com.loglens.service;

import com.loglens.dto.AppInfoResponse;
import com.loglens.dto.EchoResponse;

import java.time.Instant;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class AppService {

    private final String applicationName;
    private final String applicationVersion;

    public AppService(@Value("${spring.application.name}") String applicationName,
                      @Value("${app.version}") String applicationVersion) {
        this.applicationName = applicationName;
        this.applicationVersion = applicationVersion;
    }

    public AppInfoResponse getInfo() {
        return new AppInfoResponse(
                applicationName,
                applicationVersion,
                System.getProperty("java.version"),
                "LogLensBE đang chạy.",
                Instant.now().toString());
    }

    public EchoResponse echo(String message) {
        return new EchoResponse(applicationName, message.trim(), Instant.now().toString());
    }
}
