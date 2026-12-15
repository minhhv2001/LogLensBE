package com.loglens.service.incident;

import com.loglens.config.authentication.DeveloperAuthorizer;

public interface IncidentWriteService {
    void status(DeveloperAuthorizer.Session session, Long id, String requested);

    void note(DeveloperAuthorizer.Session session, Long id, String text, String previous);
}
