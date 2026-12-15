package com.loglens.service.project.impl;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.loglens.config.exception.IngestException;
import com.loglens.oracle.dao.ProjectDao;
import com.loglens.service.project.ProjectService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class ProjectServiceImpl implements ProjectService {
    private final ProjectDao dao;
    private final ObjectMapper mapper;

    public ProjectServiceImpl(ProjectDao dao, ObjectMapper mapper) {
        this.dao = dao;
        this.mapper = mapper;
    }

    @Override
    @Transactional(readOnly = true)
    public ObjectNode list(int limit, Long cursor) {
        if (limit < 1 || limit > 100 || cursor != null && cursor <= 0)
            throw IngestException.invalid("limit/cursor dự án không hợp lệ");
        List<Object[]> rows = dao.findPage(limit, cursor);
        ObjectNode response = mapper.createObjectNode();
        ArrayNode projects = response.putArray("projects");
        ArrayNode environments = response.putArray("projectEnvironments");
        int size = Math.min(limit, rows.size());
        for (int n = 0; n < size; n++) {
            Object[] row = rows.get(n);
            projects.add(String.valueOf(row[1]));
            environments.addObject().put("id", String.valueOf(row[0])).put("project", String.valueOf(row[1]))
                    .put("environment", String.valueOf(row[2])).put("name", String.valueOf(row[3]));
        }
        if (rows.size() > limit) response.put("nextCursor", String.valueOf(rows.get(size - 1)[0]));
        else response.putNull("nextCursor");
        return response;
    }
}
