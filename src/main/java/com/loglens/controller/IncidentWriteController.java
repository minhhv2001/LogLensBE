package com.loglens.controller;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.loglens.service.*;
import javax.servlet.http.HttpServletRequest;
import javax.validation.Valid;
import javax.validation.constraints.*;
import org.springframework.web.bind.annotation.*;

@RestController
@org.springframework.web.bind.annotation.RequestMapping({"", "/v1"})
public class IncidentWriteController {
    private final DeveloperAuthorizer auth;private final IncidentWriteService writes;private final IncidentReadService reads;
    public IncidentWriteController(DeveloperAuthorizer auth,IncidentWriteService writes,IncidentReadService reads){this.auth=auth;this.writes=writes;this.reads=reads;}
    public static class StatusRequest { @NotBlank @Size(max=50) public String status; }
    public static class NoteRequest { @NotNull @Size(max=50000) public String text; @NotNull @Size(max=50000) public String previousText; }
    @PostMapping("/incidents/{id}/status")
    public ObjectNode status(@PathVariable Long id,@Valid @RequestBody StatusRequest body,HttpServletRequest request){writes.status(auth.session(request),id,body.status);return reads.detail(id);}
    @PostMapping("/incidents/{id}/notes")
    public ObjectNode note(@PathVariable Long id,@Valid @RequestBody NoteRequest body,HttpServletRequest request){writes.note(auth.session(request),id,body.text,body.previousText);return reads.detail(id);}
}
