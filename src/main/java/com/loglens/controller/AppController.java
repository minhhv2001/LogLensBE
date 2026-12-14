package com.loglens.controller;

import lombok.extern.log4j.Log4j2;

import com.loglens.dto.AppInfoResponse;
import com.loglens.dto.EchoRequest;
import com.loglens.dto.EchoResponse;
import com.loglens.service.AppService;

import javax.validation.Valid;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@org.springframework.web.bind.annotation.RequestMapping({"", "/v1"})
@Log4j2
public class AppController {

    private final AppService appService;

    public AppController(AppService appService) {
        this.appService = appService;
    }

    @GetMapping({"/", "/info", "/api/v1/info"})
    public AppInfoResponse info() {
        log.info("API_INFO");
        return appService.getInfo();
    }

    /**
     * Sample endpoint for checking JSON requests and input validation.
     */
    @PostMapping("/api/v1/echo")
    public EchoResponse echo(@Valid @RequestBody EchoRequest request) {
        log.info("API_ECHO messageLength={}", request.getMessage().length());
        return appService.echo(request.getMessage());
    }
}
