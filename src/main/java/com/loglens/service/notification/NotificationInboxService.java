package com.loglens.service.notification;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.loglens.oracle.entity.LlDeveloper;

public interface NotificationInboxService {
    ObjectNode list(LlDeveloper developer, int limit, String cursor, Boolean read, String project, String environment);

    ObjectNode changes(LlDeveloper developer, int limit, Long after);

    ObjectNode changes(LlDeveloper developer, int limit, Long after, String pendingIds);

    ObjectNode read(LlDeveloper developer, Long id);

    ObjectNode readIncident(LlDeveloper developer, Long incidentId);

    ObjectNode readIncident(LlDeveloper developer, Long incidentId, Long upToId);

    ObjectNode readAll(LlDeveloper developer, Long upToId);
}
