package com.loglens.controller;

import lombok.extern.log4j.Log4j2;


import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.loglens.service.*;

import javax.servlet.http.HttpServletRequest;
import javax.validation.Valid;
import javax.validation.constraints.*;

import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@org.springframework.web.bind.annotation.RequestMapping({"", "/v1"})
@Log4j2
public class DeviceController {
    private final DeveloperAuthorizer auth;
    private final DeviceRegistrationService service;
    private final ObjectMapper mapper;

    public DeviceController(DeveloperAuthorizer auth, DeviceRegistrationService service, ObjectMapper mapper) {
        this.auth = auth;
        this.service = service;
        this.mapper = mapper;
    }

    public static class Register {
        @NotBlank
        @Pattern(regexp = "[A-Za-z0-9_-]{8,255}")
        public String installationId;
        @NotBlank
        @Size(max = 2000)
        @Pattern(regexp = "[!-~]+")
        public String token;
        @NotBlank
        @Pattern(regexp = "android")
        public String platform;
        @NotBlank
        @Pattern(regexp = "fcm")
        public String provider;
    }

    @PostMapping("/devices")
    public ObjectNode register(@Valid @RequestBody Register body, HttpServletRequest request) {
        log.info("API_REGISTER_FCM_DEVICE");
        DeveloperAuthorizer.Session session = auth.session(request);
        service.register(session, body.installationId, body.token);
        log.info("FCM_DEVICE_REGISTRATION_COMMITTED");
        return mapper.createObjectNode().put("installationId", session.deviceId).put("registered", true);
    }

    @DeleteMapping("/devices/{id}")
    public ResponseEntity<Void> remove(@PathVariable String id, HttpServletRequest request) {
        log.info("API_REMOVE_FCM_DEVICE");
        service.remove(auth.session(request), id);
        log.info("FCM_DEVICE_REMOVAL_COMMITTED");
        return ResponseEntity.noContent().build();
    }
}
