package com.loglens.service.app.impl;

import com.loglens.service.app.AppService;
import com.loglens.service.app.model.response.AppInfoResponse;
import com.loglens.service.app.model.response.EchoResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Instant;

@Service("appService")
public class AppServiceImpl implements AppService {

    private final String applicationName;
    private final String applicationVersion;

    public AppServiceImpl(@Value("${spring.application.name}") String applicationName,
            @Value("${app.version}") String applicationVersion) {
        this.applicationName = applicationName;
        this.applicationVersion = applicationVersion;
    }

    @Override
    public AppInfoResponse getInfo() {
        return new AppInfoResponse(
                applicationName,
                applicationVersion,
                System.getProperty("java.version"),
                "LogLensBE đang chạy.",
                Instant.now().toString());
    }

    @Override
    public EchoResponse echo(String message) {
        return new EchoResponse(applicationName, message.trim(), Instant.now().toString());
    }
}
