package com.loglens.controller;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.loglens.config.authentication.DeveloperAuthorizer;
import com.loglens.service.project.ProjectService;
import lombok.extern.log4j.Log4j2;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;

@RestController
@RequestMapping({"", "/v1"})
@Log4j2
public class ProjectController {
    private final DeveloperAuthorizer auth;
    private final ProjectService projects;

    public ProjectController(DeveloperAuthorizer auth, ProjectService projects) {
        this.auth = auth;
        this.projects = projects;
    }

    @GetMapping("/projects")
    public ObjectNode list(@RequestParam(defaultValue = "100") int limit, @RequestParam(required = false) Long cursor,
            HttpServletRequest request) {
        log.info("API_LIST_PROJECTS limit={} cursor={}", limit, cursor);
        auth.require(request);
        return projects.list(limit, cursor);
    }
}
