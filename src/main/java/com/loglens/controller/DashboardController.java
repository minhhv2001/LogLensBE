package com.loglens.controller;

import com.loglens.dto.DashboardResponse;
import com.loglens.service.DashboardService;
import com.loglens.service.IngestAuthorizer;
import javax.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;

@RestController
@org.springframework.web.bind.annotation.RequestMapping({"", "/v1"})
public class DashboardController {
    private final DashboardService service;private final IngestAuthorizer authorizer;
    public DashboardController(DashboardService service,IngestAuthorizer authorizer){this.service=service;this.authorizer=authorizer;}
    @GetMapping("/dashboard")
    public DashboardResponse get(@RequestParam(required=false)String project,@RequestParam(required=false)String environment,
            @RequestParam(required=false)Long from,@RequestParam(required=false)Long to,HttpServletRequest request){
        authorizer.checkRead(request);return service.get(project,environment,from,to);
    }
}
