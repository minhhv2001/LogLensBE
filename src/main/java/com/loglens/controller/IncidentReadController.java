package com.loglens.controller;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.loglens.config.authentication.IngestAuthorizer;
import com.loglens.service.incident.IncidentReadService;
import lombok.extern.log4j.Log4j2;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;

@RestController
@RequestMapping({"", "/v1"})
@Log4j2
public class IncidentReadController {
    private final IncidentReadService service;
    private final IngestAuthorizer authorizer;

    public IncidentReadController(IncidentReadService service, IngestAuthorizer authorizer) {
        this.service = service;
        this.authorizer = authorizer;
    }

    @GetMapping("/incidents")
    public ObjectNode list(@RequestParam(defaultValue = "100") int limit, @RequestParam(required = false) String cursor,
            @RequestParam(required = false) String project, @RequestParam(required = false) String environment,
            @RequestParam(required = false) Long from, @RequestParam(required = false) Long to,
            @RequestParam(defaultValue = "false") boolean analyzedOnly,
            @RequestParam(required = false) String status, @RequestParam(required = false) String severity,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String function, @RequestParam(required = false) String source,
            @RequestParam(required = false) String exceptionType, HttpServletRequest request) {
        log.info("API_LIST_INCIDENTS limit={} hasCursor={} from={} to={}", limit, cursor != null, from, to);
        Long developerId = authorizer.developerIdForRead(request);
        return service.withReadState(
                service.list(limit, cursor, project, environment, from, to, analyzedOnly, status, severity, q, function,
                        source, exceptionType), developerId);
    }

    @GetMapping("/incidents/{id}")
    public ObjectNode detail(@PathVariable Long id, HttpServletRequest request) {
        log.info("API_INCIDENT_DETAIL logId={}", id);
        Long developerId = authorizer.developerIdForRead(request);
        return service.withReadState(service.detail(id), developerId);
    }
}
