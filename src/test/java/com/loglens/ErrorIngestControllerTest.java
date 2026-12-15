package com.loglens;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.loglens.config.application.GlobalExceptionHandler;
import com.loglens.config.application.JsonBodyLimitFilter;
import com.loglens.config.authentication.IngestAuthorizer;
import com.loglens.config.exception.IngestException;
import com.loglens.controller.ErrorIngestController;
import com.loglens.oracle.entity.LlAnalysisJob;
import com.loglens.oracle.entity.LlErrorLog;
import com.loglens.service.ingest.ErrorIngestService;
import com.loglens.service.ingest.ErrorPayloadNormalizer;
import com.loglens.service.ingest.model.request.ErrorIngestRequest;
import com.loglens.service.ingest.model.response.ErrorIngestResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.TransactionSystemException;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletRequestWrapper;
import java.time.Instant;
import java.util.Collections;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Standalone MockMvc only; deliberately does not load Spring Boot/JPA or connect to any database.
 */
class ErrorIngestControllerTest {
    private final ErrorIngestService service = mock(ErrorIngestService.class);
    private final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules()
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
    private MockMvc mvc;

    @BeforeEach
    void setup() {
        mvc = build("test-ingest-key");
        when(service.accept(any())).thenReturn(response(false));
    }

    private MockMvc build(String key) {
        return MockMvcBuilders.standaloneSetup(new ErrorIngestController(service, new IngestAuthorizer(key)))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setMessageConverters(new MappingJackson2HttpMessageConverter(mapper))
                .addFilters(new JsonBodyLimitFilter(2097152, mapper)).build();
    }

    private ErrorIngestResponse response(boolean duplicate) {
        LlErrorLog log = new ErrorPayloadNormalizer(mapper).normalize(ErrorPayloadNormalizerTest.request()).log;
        log.setId(25L);
        log.setReceivedDate(Instant.parse("2026-12-14T03:30:05Z"));
        LlAnalysisJob job = new LlAnalysisJob();
        job.setId(50L);
        return new ErrorIngestResponse(log, job, "HRM", duplicate);
    }

    private String json() throws Exception {
        return mapper.writeValueAsString(ErrorPayloadNormalizerTest.request());
    }

    @Test
    void receivesVietnameseJsonAndReturns202WithBothStatuses() throws Exception {
        mvc.perform(post("/logs").header("X-LogLens-Key", "test-ingest-key").contentType(MediaType.APPLICATION_JSON)
                        .content(json()))
                .andExpect(status().isAccepted()).andExpect(jsonPath("$.logId").value(25))
                .andExpect(jsonPath("$.status").value(1))
                .andExpect(jsonPath("$.analysisStatus").value("PENDING"))
                .andExpect(jsonPath("$.duplicate").value(false))
                .andExpect(jsonPath("$.occurredAt").value("2026-12-14T03:30:00.123456Z"));
        ArgumentCaptor<ErrorIngestRequest> message = ArgumentCaptor.forClass(
                ErrorIngestRequest.class);
        verify(service).accept(message.capture());
        assertThat(message.getValue().getCodeAuthor()).isEqualTo("Nguyễn Văn A");
    }

    @Test
    void replayUses200AndPreservesSameLogId() throws Exception {
        when(service.accept(any())).thenReturn(response(true));
        mvc.perform(post("/logs").header("X-LogLens-Key", "test-ingest-key").contentType(MediaType.APPLICATION_JSON)
                        .content(json()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.duplicate").value(true))
                .andExpect(jsonPath("$.logId").value(25));
    }

    @Test
    void missingFieldsAndWrongJsonTypesDoNotReachPersistence() throws Exception {
        mvc.perform(post("/logs").header("X-LogLens-Key", "test-ingest-key").contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors.stackTrace").exists())
                .andExpect(jsonPath("$.fieldErrors.occurredAt").exists());
        mvc.perform(post("/logs").header("X-LogLens-Key", "test-ingest-key").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"context\":[]}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_JSON"));
        verifyNoInteractions(service);
    }

    @Test
    void duplicateJsonKeysUnknownFieldsAndOversizedStringsAreRejected() throws Exception {
        mvc.perform(post("/logs").header("X-LogLens-Key", "test-ingest-key").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"project\":\"HRM\",\"project\":\"KPI\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_JSON"));
        mvc.perform(post("/logs").header("X-LogLens-Key", "test-ingest-key").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":3}"))
                .andExpect(status().isBadRequest());
        ErrorIngestRequest message = ErrorPayloadNormalizerTest.request();
        message.setCodeAuthor(String.join("", Collections.nCopies(501, "a")));
        mvc.perform(post("/logs").header("X-LogLens-Key", "test-ingest-key").contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(message)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors.codeAuthor").exists());
        verifyNoInteractions(service);
    }

    @Test
    void unknownProjectConflictAndStorageFailuresHaveSafeStructuredErrors() throws Exception {
        doThrow(new IngestException(HttpStatus.CONFLICT, "EVENT_CONTENT_CONFLICT",
                "eventId khác nội dung")).when(service).accept(any());
        mvc.perform(post("/logs").header("X-LogLens-Key", "test-ingest-key").contentType(MediaType.APPLICATION_JSON)
                        .content(json()))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("EVENT_CONTENT_CONFLICT"));
        doThrow(new DataAccessResourceFailureException("internal SQL details that must not be returned")).when(service)
                .accept(any());
        String result = mvc.perform(
                        post("/logs").header("X-LogLens-Key", "test-ingest-key").contentType(MediaType.APPLICATION_JSON)
                                .content(json()))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("STORAGE_UNAVAILABLE"))
                .andReturn().getResponse().getContentAsString();
        assertThat(result).doesNotContain("internal SQL details");
    }

    @Test
    void commitFailureIsRetryableAndDoesNotExposeTransactionDetails() throws Exception {
        doThrow(new TransactionSystemException("private transaction detail")).when(
                service).accept(any());
        String result = mvc.perform(
                        post("/logs").header("X-LogLens-Key", "test-ingest-key").contentType(MediaType.APPLICATION_JSON)
                                .content(json()))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("STORAGE_UNAVAILABLE"))
                .andReturn().getResponse().getContentAsString();
        assertThat(result).doesNotContain("private transaction detail");
    }

    @Test
    void keyIsRequiredIncludingTrailingSlashAndNeverEchoedBack() throws Exception {
        for (String path : new String[]{"/logs", "/logs/"}) {
            String result = mvc.perform(
                            post(path).header("X-LogLens-Key", "wrong-test-key").contentType(MediaType.APPLICATION_JSON)
                                    .content(json()))
                    .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("INVALID_INGEST_KEY"))
                    .andReturn().getResponse().getContentAsString();
            assertThat(result).doesNotContain("wrong-test-key", "test-ingest-key");
        }
        verifyNoInteractions(service);
    }

    @Test
    void unconfiguredKeyAllowsOnlyDirectLoopbackWithoutTrustingForwardedHeaders() throws Exception {
        mvc = build("");
        mvc.perform(post("/logs").contentType(MediaType.APPLICATION_JSON).content(json()).with(req -> {
            req.setRemoteAddr("127.0.0.1");
            return req;
        })).andExpect(status().isAccepted());
        clearInvocations(service);
        mvc.perform(post("/logs").header("X-Forwarded-For", "127.0.0.1").contentType(MediaType.APPLICATION_JSON)
                .content(json())
                .with(req -> {
                    req.setRemoteAddr("203.0.113.10");
                    return req;
                })).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("INGEST_KEY_REQUIRED"));
        verifyNoInteractions(service);
    }

    @Test
    void rejectsLargeKnownAndUnknownLengthBodiesBeforeJsonDeserialization() throws Exception {
        mvc.perform(post("/logs").contentType(MediaType.APPLICATION_JSON).content(new byte[2097153]))
                .andExpect(status().isPayloadTooLarge()).andExpect(jsonPath("$.code").value("PAYLOAD_TOO_LARGE"));
        MockHttpServletRequest raw = new MockHttpServletRequest("POST", "/logs");
        raw.setContentType("application/json");
        raw.setContent(new byte[129]);
        HttpServletRequest chunked = new HttpServletRequestWrapper(raw) {
            @Override
            public long getContentLengthLong() {
                return -1;
            }

            @Override
            public int getContentLength() {
                return -1;
            }
        };
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        new JsonBodyLimitFilter(128, mapper).doFilter(chunked, response, chain);
        assertThat(response.getStatus()).isEqualTo(413);
        assertThat(chain.getRequest()).isNull();
        verifyNoInteractions(service);
    }

    @Test
    void rejectedContentTypeDoesNotCallService() throws Exception {
        mvc.perform(post("/logs").contentType(MediaType.TEXT_PLAIN).content("exception"))
                .andExpect(status().isUnsupportedMediaType());
        verifyNoInteractions(service);
    }
}
