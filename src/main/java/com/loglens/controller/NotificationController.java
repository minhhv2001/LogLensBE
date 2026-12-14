package com.loglens.controller;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.loglens.service.*;
import javax.servlet.http.HttpServletRequest;
import javax.validation.Valid;
import javax.validation.constraints.*;
import org.springframework.web.bind.annotation.*;

@RestController
@org.springframework.web.bind.annotation.RequestMapping({"", "/v1"})
public class NotificationController {
    private final DeveloperAuthorizer auth;private final NotificationInboxService service;
    public NotificationController(DeveloperAuthorizer auth,NotificationInboxService service){this.auth=auth;this.service=service;}
    @GetMapping("/notifications")
    public ObjectNode list(@RequestParam(defaultValue="30")int limit,@RequestParam(required=false)String cursor,
            @RequestParam(required=false)Boolean read,@RequestParam(required=false)String project,
            @RequestParam(required=false)String environment,HttpServletRequest request){
        return service.list(auth.require(request),limit,cursor,read,project,environment);
    }
    @GetMapping("/notifications/changes")
    public ObjectNode changes(@RequestParam(defaultValue="100")int limit,@RequestParam(defaultValue="0")Long afterId,HttpServletRequest request){return service.changes(auth.require(request),limit,afterId);}
    public static class ReadRequest { @NotNull @AssertTrue public Boolean read; }
    public static class ReadAllRequest { @NotNull @Positive public Long upToId; }
    @PostMapping("/notifications/{id}/read")
    public ObjectNode read(@PathVariable Long id,@Valid @RequestBody ReadRequest body,HttpServletRequest request){return service.read(auth.require(request),id);}
    @PostMapping("/notifications/incident/{incidentId}/read")
    public ObjectNode readIncident(@PathVariable Long incidentId,@Valid @RequestBody ReadRequest body,HttpServletRequest request){return service.readIncident(auth.require(request),incidentId);}
    @PostMapping("/notifications/read-all")
    public ObjectNode readAll(@Valid @RequestBody ReadAllRequest body,HttpServletRequest request){return service.readAll(auth.require(request),body.upToId);}
}
