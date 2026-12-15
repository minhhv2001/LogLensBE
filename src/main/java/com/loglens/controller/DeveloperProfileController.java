package com.loglens.controller;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.loglens.config.authentication.DeveloperAuthorizer;
import com.loglens.service.profile.DeveloperProfileService;
import lombok.extern.log4j.Log4j2;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;
import javax.validation.constraints.Email;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Size;
import javax.validation.Valid;

@RestController
@RequestMapping({"", "/v1"})
@Log4j2
public class DeveloperProfileController {
    private final DeveloperAuthorizer auth;
    private final DeveloperProfileService profiles;

    public DeveloperProfileController(DeveloperAuthorizer auth, DeveloperProfileService profiles) {
        this.auth = auth;
        this.profiles = profiles;
    }

    public static class ProfileRequest {
        @NotBlank
        @Size(max = 500)
        public String name;
        @NotNull
        @Size(max = 50)
        public String phoneNumber;
        @Email
        @Size(max = 255)
        public String email;
    }

    public static class AvatarRequest {
        @NotNull
        @Size(max = 140000)
        public String image;
    }

    @GetMapping("/developers/me")
    public ObjectNode get(HttpServletRequest request) {
        DeveloperAuthorizer.Session session = auth.session(request);
        log.info("API_DEVELOPER_PROFILE developerId={}", session.developer.getId());
        return profiles.get(session);
    }

    @PutMapping("/developers/me")
    public ObjectNode update(@Valid @RequestBody ProfileRequest body, HttpServletRequest request) {
        DeveloperAuthorizer.Session session = auth.session(request);
        log.info("API_UPDATE_DEVELOPER_PROFILE developerId={}", session.developer.getId());
        return profiles.update(session, body.name, body.phoneNumber, body.email);
    }

    @PutMapping("/developers/me/avatar")
    public ObjectNode avatar(@Valid @RequestBody AvatarRequest body, HttpServletRequest request) {
        DeveloperAuthorizer.Session session = auth.session(request);
        log.info("API_UPDATE_DEVELOPER_AVATAR developerId={} imageLength={}", session.developer.getId(),
                body.image.length());
        return profiles.avatar(session, body.image);
    }
}
