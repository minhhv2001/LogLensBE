package com.loglens.controller;

import com.loglens.dto.StatisticsResponse;
import com.loglens.service.*;
import javax.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;

@RestController
@org.springframework.web.bind.annotation.RequestMapping({"", "/v1"})
public class StatisticsController {
    private final StatisticsService service;private final IngestAuthorizer auth;
    public StatisticsController(StatisticsService service,IngestAuthorizer auth){this.service=service;this.auth=auth;}
    @GetMapping("/statistics")
    public StatisticsResponse get(@RequestParam(required=false)Integer year,@RequestParam(required=false)String project,
            @RequestParam(required=false)String environment,@RequestParam(required=false)String exceptionType,
            @RequestParam(defaultValue="DESC")String projectOrder,HttpServletRequest request){
        auth.checkRead(request);return service.get(year,project,environment,exceptionType,projectOrder);
    }
}
