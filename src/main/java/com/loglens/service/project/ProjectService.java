package com.loglens.service.project;

import com.fasterxml.jackson.databind.node.ObjectNode;

public interface ProjectService {
    ObjectNode list(int limit, Long cursor);
}
