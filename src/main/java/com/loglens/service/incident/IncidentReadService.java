package com.loglens.service.incident;

import com.fasterxml.jackson.databind.node.ObjectNode;

public interface IncidentReadService {
    ObjectNode withReadState(ObjectNode response, Long developerId);

    ObjectNode list(int limit, String cursor, String project, String environment, Long from, Long to);

    ObjectNode list(int limit, String cursor, String project, String environment, Long from, Long to,
            boolean analyzedOnly);

    ObjectNode list(int limit, String cursor, String project, String environment, Long from, Long to,
            boolean analyzedOnly, String status, String severity, String q, String function, String source);

    ObjectNode list(int limit, String cursor, String project, String environment, Long from, Long to,
            boolean analyzedOnly, String status, String severity, String q, String function, String source,
            String exceptionType);

    ObjectNode detail(Long id);
}
