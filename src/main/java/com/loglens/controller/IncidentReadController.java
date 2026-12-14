package com.loglens.controller;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.loglens.service.IncidentReadService;
import com.loglens.service.IngestAuthorizer;
import javax.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;

@RestController
@org.springframework.web.bind.annotation.RequestMapping({"", "/v1"})
public class IncidentReadController {
    private final IncidentReadService service;private final IngestAuthorizer authorizer;
    public IncidentReadController(IncidentReadService service,IngestAuthorizer authorizer){this.service=service;this.authorizer=authorizer;}
    @GetMapping("/incidents")
    public ObjectNode list(@RequestParam(defaultValue="100")int limit,@RequestParam(required=false)String cursor,
            @RequestParam(required=false)String project,@RequestParam(required=false)String environment,
            @RequestParam(required=false)Long from,@RequestParam(required=false)Long to,@RequestParam(defaultValue="false")boolean analyzedOnly,
            @RequestParam(required=false)String status,@RequestParam(required=false)String severity,@RequestParam(required=false)String q,
            @RequestParam(required=false)String function,@RequestParam(required=false)String source,@RequestParam(required=false)String exceptionType,HttpServletRequest request){
        authorizer.checkRead(request);return service.list(limit,cursor,project,environment,from,to,analyzedOnly,status,severity,q,function,source,exceptionType);
    }
    @GetMapping("/incidents/{id}")
    public ObjectNode detail(@PathVariable Long id,HttpServletRequest request){authorizer.checkRead(request);return service.detail(id);}
}
