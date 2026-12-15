package com.loglens.controller;

import com.loglens.config.authentication.IngestAuthorizer;
import com.loglens.service.statistics.model.response.StatisticsResponse;
import com.loglens.service.statistics.StatisticsService;
import lombok.extern.log4j.Log4j2;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;

@RestController
@RequestMapping({"", "/v1"})
@Log4j2
public class StatisticsController {
    private final StatisticsService service;
    private final IngestAuthorizer auth;

    public StatisticsController(StatisticsService service, IngestAuthorizer auth) {
        this.service = service;
        this.auth = auth;
    }

    @GetMapping("/statistics")
    public StatisticsResponse get(@RequestParam(required = false) Integer year,
            @RequestParam(required = false) String project,
            @RequestParam(required = false) String environment, @RequestParam(required = false) String exceptionType,
            @RequestParam(defaultValue = "DESC") String projectOrder, HttpServletRequest request) {
        log.info("API_STATISTICS year={}", year);
        auth.checkRead(request);
        return service.get(year, project, environment, exceptionType, projectOrder);
    }
}
