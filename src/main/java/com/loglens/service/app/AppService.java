package com.loglens.service.app;

import com.loglens.service.app.model.response.AppInfoResponse;
import com.loglens.service.app.model.response.EchoResponse;

public interface AppService {
    AppInfoResponse getInfo();

    EchoResponse echo(String message);
}
