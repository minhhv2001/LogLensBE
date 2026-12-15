package com.loglens.controller;

import com.loglens.config.authentication.DeveloperAuthorizer;
import com.loglens.service.developertop.DeveloperTopService;
import com.loglens.service.developertop.model.response.DeveloperTopResponse;
import lombok.extern.log4j.Log4j2;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;

@RestController
@RequestMapping({"", "/v1"})
@Log4j2
public class DeveloperTopController {
    private final DeveloperTopService service;
    private final DeveloperAuthorizer auth;

    public DeveloperTopController(DeveloperTopService service, DeveloperAuthorizer auth) {
        this.service = service;
        this.auth = auth;
    }

    @GetMapping("/statistics/developers/top")
    public DeveloperTopResponse get(@RequestParam(required = false) Integer year,
            @RequestParam(required = false) Integer month,
            @RequestParam(required = false) String fromDate, @RequestParam(required = false) String toDate,
            @RequestParam(defaultValue = "INCIDENTS") String metric, @RequestParam(required = false) String project,
            @RequestParam(required = false) String environment, @RequestParam(defaultValue = "20") int limit,
            HttpServletRequest request) {
        DeveloperAuthorizer.Session session = auth.session(request);
        log.info("API_DEVELOPER_TOP viewerId={} year={} month={}", session.developer.getId(), year, month);
        return service.get(year, month, fromDate, toDate, metric, project, environment, limit);
    }
}
