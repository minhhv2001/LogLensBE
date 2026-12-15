package com.loglens.service.device;

import com.loglens.config.authentication.DeveloperAuthorizer;

public interface DeviceRegistrationService {
    void register(DeveloperAuthorizer.Session session, String installation, String token);

    void remove(DeveloperAuthorizer.Session session, String installation);
}
