package com.loglens.controller;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.loglens.config.authentication.DeveloperAuthorizer;
import com.loglens.service.device.DeviceRegistrationService;
import lombok.extern.log4j.Log4j2;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Pattern;
import javax.validation.constraints.Size;
import javax.validation.Valid;

@RestController
@RequestMapping({"", "/v1"})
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
