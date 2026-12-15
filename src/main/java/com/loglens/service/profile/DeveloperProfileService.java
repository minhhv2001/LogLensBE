package com.loglens.service.profile;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.loglens.config.authentication.DeveloperAuthorizer;

public interface DeveloperProfileService {
    ObjectNode get(DeveloperAuthorizer.Session session);

    ObjectNode update(DeveloperAuthorizer.Session session, String name, String phone, String email);

    ObjectNode avatar(DeveloperAuthorizer.Session session, String image);
}
