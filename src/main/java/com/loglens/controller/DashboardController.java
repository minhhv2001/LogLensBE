package com.loglens.controller;

import com.loglens.config.authentication.IngestAuthorizer;
import com.loglens.service.dashboard.DashboardService;
import com.loglens.service.dashboard.model.response.DashboardResponse;
import lombok.extern.log4j.Log4j2;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;

@RestController
@RequestMapping({"", "/v1"})
@Log4j2
public class DashboardController {
    private final DashboardService service;
    private final IngestAuthorizer authorizer;

    public DashboardController(DashboardService service, IngestAuthorizer authorizer) {
        this.service = service;
        this.authorizer = authorizer;
    }

    @GetMapping("/dashboard")
    public DashboardResponse get(@RequestParam(required = false) String project,
            @RequestParam(required = false) String environment,
            @RequestParam(required = false) Long from, @RequestParam(required = false) Long to,
            HttpServletRequest request) {
        log.info("API_DASHBOARD from={} to={}", from, to);
        authorizer.checkRead(request);
        return service.get(project, environment, from, to);
    }
}
