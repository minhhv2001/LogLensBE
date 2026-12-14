package com.loglens.controller;

import lombok.extern.log4j.Log4j2;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.*;
import com.loglens.service.DeveloperAuthorizer;
import com.loglens.exception.IngestException;

import java.util.List;
import javax.persistence.*;
import javax.servlet.http.HttpServletRequest;

import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@org.springframework.web.bind.annotation.RequestMapping({"", "/v1"})
@Log4j2
public class ProjectController {
    private final DeveloperAuthorizer auth;
    private final ObjectMapper mapper;
    private final EntityManager em;

    public ProjectController(DeveloperAuthorizer auth, ObjectMapper mapper, EntityManager em) {
        this.auth = auth;
        this.mapper = mapper;
        this.em = em;
    }

    @GetMapping("/projects")
    @Transactional(readOnly = true)
    public ObjectNode list(@RequestParam(defaultValue = "100") int limit, @RequestParam(required = false) Long cursor, HttpServletRequest request) {
        log.info("API_LIST_PROJECTS limit={} cursor={}", limit, cursor);
        auth.require(request);
        if (limit < 1 || limit > 100 || cursor != null && cursor <= 0)
            throw IngestException.invalid("limit/cursor dự án không hợp lệ");
        TypedQuery<Object[]> query = em.createQuery("select p.id,p.codeProject,p.environment,p.nameProject from LlProject p" + (cursor == null ? "" : " where p.id>:after") + " order by p.id asc", Object[].class);
        if (cursor != null) query.setParameter("after", cursor);
        List<Object[]> rows = query.setMaxResults(limit + 1).getResultList();
        ObjectNode response = mapper.createObjectNode();
        ArrayNode projects = response.putArray("projects");
        ArrayNode environments = response.putArray("projectEnvironments");
        int size = Math.min(limit, rows.size());
        for (int n = 0; n < size; n++) {
            Object[] row = rows.get(n);
            projects.add(String.valueOf(row[1]));
            environments.addObject().put("id", String.valueOf(row[0])).put("project", String.valueOf(row[1])).put("environment", String.valueOf(row[2])).put("name", String.valueOf(row[3]));
        }
        if (rows.size() > limit) response.put("nextCursor", String.valueOf(rows.get(size - 1)[0]));
        else response.putNull("nextCursor");
        return response;
    }
}
