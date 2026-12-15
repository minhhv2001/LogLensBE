package com.loglens.service.auth;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.loglens.config.authentication.DeveloperAuthorizer;
import com.loglens.oracle.entity.LlDeveloper;

public interface DeveloperAuthService {
    ObjectNode login(String username, String password, String remote, String device);

    void sendCode(DeveloperAuthorizer.Session session, String purpose);

    void forgot(String address, String remote);

    ObjectNode changePassword(DeveloperAuthorizer.Session session, String current, String next, String code);

    void resetPassword(String address, String next, String code, String remote);

    ObjectNode verifyEmail(DeveloperAuthorizer.Session session, String code);

    void logout(DeveloperAuthorizer.Session session);

    LlDeveloper create(DeveloperAuthorizer.Session session, String username, String name, String code, String address);
}
