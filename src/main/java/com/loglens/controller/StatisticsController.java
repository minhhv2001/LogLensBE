package com.loglens.controller;

import lombok.extern.log4j.Log4j2;

import com.loglens.dto.StatisticsResponse;
import com.loglens.service.*;

import javax.servlet.http.HttpServletRequest;

import org.springframework.web.bind.annotation.*;

@RestController
@org.springframework.web.bind.annotation.RequestMapping({"", "/v1"})
@Log4j2
public class StatisticsController {
    private final StatisticsService service;
    private final IngestAuthorizer auth;

    public StatisticsController(StatisticsService service, IngestAuthorizer auth) {
        this.service = service;
        this.auth = auth;
    }

    @GetMapping("/statistics")
    public StatisticsResponse get(@RequestParam(required = false) Integer year, @RequestParam(required = false) String project,
                                  @RequestParam(required = false) String environment, @RequestParam(required = false) String exceptionType,
                                  @RequestParam(defaultValue = "DESC") String projectOrder, HttpServletRequest request) {
        log.info("API_STATISTICS year={}", year);
        auth.checkRead(request);
        return service.get(year, project, environment, exceptionType, projectOrder);
    }
}
