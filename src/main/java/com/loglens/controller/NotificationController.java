package com.loglens.controller;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.loglens.config.authentication.DeveloperAuthorizer;
import com.loglens.service.notification.NotificationInboxService;
import lombok.extern.log4j.Log4j2;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;
import javax.validation.constraints.AssertTrue;
import javax.validation.constraints.Min;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Positive;
import javax.validation.Valid;

@RestController
@RequestMapping({"", "/v1"})
@Log4j2
public class NotificationController {
    private final DeveloperAuthorizer auth;
    private final NotificationInboxService service;

    public NotificationController(DeveloperAuthorizer auth, NotificationInboxService service) {
        this.auth = auth;
        this.service = service;
    }

    @GetMapping("/notifications")
    public ObjectNode list(@RequestParam(defaultValue = "30") int limit, @RequestParam(required = false) String cursor,
            @RequestParam(required = false) Boolean read, @RequestParam(required = false) String project,
            @RequestParam(required = false) String environment, HttpServletRequest request) {
        log.info("API_LIST_NOTIFICATIONS limit={} hasCursor={} read={}", limit, cursor != null, read);
        return service.list(auth.require(request), limit, cursor, read, project, environment);
    }

    @GetMapping("/notifications/changes")
    public ObjectNode changes(@RequestParam(defaultValue = "100") int limit,
            @RequestParam(defaultValue = "0") Long afterId, @RequestParam(required = false) String pendingIds,
            HttpServletRequest request) {
        log.info("API_NOTIFICATION_CHANGES limit={} afterId={}", limit, afterId);
        return service.changes(auth.require(request), limit, afterId, pendingIds);
    }

    public static class ReadRequest {
        @NotNull
        @AssertTrue
        public Boolean read;
        @Min(0)
        public Long upToId;
    }

    public static class ReadAllRequest {
        @NotNull
        @Positive
        public Long upToId;
    }

    @PostMapping("/notifications/{id}/read")
    public ObjectNode read(@PathVariable Long id, @Valid @RequestBody ReadRequest body, HttpServletRequest request) {
        log.info("API_READ_NOTIFICATION notificationId={}", id);
        ObjectNode result = service.read(auth.require(request), id);
        log.info("NOTIFICATION_READ_COMMITTED notificationId={}", id);
        return result;
    }

    @PostMapping("/notifications/incident/{incidentId}/read")
    public ObjectNode readIncident(@PathVariable Long incidentId, @Valid @RequestBody ReadRequest body,
            HttpServletRequest request) {
        log.info("API_READ_INCIDENT_NOTIFICATIONS logId={}", incidentId);
        ObjectNode result = service.readIncident(auth.require(request), incidentId, body.upToId);
        log.info("INCIDENT_NOTIFICATIONS_READ_COMMITTED logId={}", incidentId);
        return result;
    }

    @PostMapping("/notifications/read-all")
    public ObjectNode readAll(@Valid @RequestBody ReadAllRequest body, HttpServletRequest request) {
        log.info("API_READ_ALL_NOTIFICATIONS upToId={}", body.upToId);
        ObjectNode result = service.readAll(auth.require(request), body.upToId);
        log.info("NOTIFICATIONS_READ_ALL_COMMITTED upToId={} updated={}", body.upToId, result.path("updated").asInt());
        return result;
    }
}
