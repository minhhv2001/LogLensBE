package com.loglens.controller;

import lombok.extern.log4j.Log4j2;


import com.fasterxml.jackson.databind.node.ObjectNode;
import com.loglens.service.*;

import javax.servlet.http.HttpServletRequest;
import javax.validation.Valid;
import javax.validation.constraints.*;

import org.springframework.web.bind.annotation.*;

@RestController
@org.springframework.web.bind.annotation.RequestMapping({"", "/v1"})
@Log4j2
public class IncidentWriteController {
    private final DeveloperAuthorizer auth;
    private final IncidentWriteService writes;
    private final IncidentReadService reads;

    public IncidentWriteController(DeveloperAuthorizer auth, IncidentWriteService writes, IncidentReadService reads) {
        this.auth = auth;
        this.writes = writes;
        this.reads = reads;
    }

    public static class StatusRequest {
        @NotBlank
        @Size(max = 50)
        public String status;
    }

    public static class NoteRequest {
        @NotNull
        @Size(max = 50000)
        public String text;
        @NotNull
        @Size(max = 50000)
        public String previousText;
    }

    @PostMapping("/incidents/{id}/status")
    public ObjectNode status(@PathVariable Long id, @Valid @RequestBody StatusRequest body, HttpServletRequest request) {
        log.info("API_UPDATE_INCIDENT_STATUS logId={}", id);
        DeveloperAuthorizer.Session session=auth.session(request);
        writes.status(session, id, body.status);
        log.info("INCIDENT_STATUS_COMMITTED logId={} requestedStatus={}", id, body.status.trim());
        return reads.withReadState(reads.detail(id),session.developer.getId());
    }

    @PostMapping("/incidents/{id}/notes")
    public ObjectNode note(@PathVariable Long id, @Valid @RequestBody NoteRequest body, HttpServletRequest request) {
        log.info("API_UPDATE_INCIDENT_NOTE logId={} noteLength={}", id, body.text.length());
        DeveloperAuthorizer.Session session=auth.session(request);
        writes.note(session, id, body.text, body.previousText);
        log.info("INCIDENT_NOTE_COMMITTED logId={} noteLength={}", id, body.text.length());
        return reads.withReadState(reads.detail(id),session.developer.getId());
    }
}
