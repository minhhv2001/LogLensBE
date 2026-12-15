package com.loglens.controller;

import com.loglens.config.authentication.IngestAuthorizer;
import com.loglens.service.ingest.ErrorIngestService;
import com.loglens.service.ingest.model.request.ErrorIngestRequest;
import com.loglens.service.ingest.model.response.ErrorIngestResponse;
import lombok.extern.log4j.Log4j2;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;
import javax.validation.Valid;

@RestController
@RequestMapping({"", "/v1"})
@Log4j2
public class ErrorIngestController {
    private final ErrorIngestService service;
    private final IngestAuthorizer authorizer;

    public ErrorIngestController(ErrorIngestService service, IngestAuthorizer authorizer) {
        this.service = service;
        this.authorizer = authorizer;
    }

    @PostMapping(value = "/logs", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ErrorIngestResponse> receive(@Valid @RequestBody ErrorIngestRequest message,
            HttpServletRequest request) {
        log.info("API_RECEIVE_EXCEPTION stackLength={}", message.getStackTrace().length());
        authorizer.check(request);
        ErrorIngestResponse result = service.accept(message);
        return ResponseEntity.status(result.isDuplicate() ? HttpStatus.OK : HttpStatus.ACCEPTED).body(result);
    }
}
