package com.loglens;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.loglens.client.ai.GeminiAnalysisClient;
import com.loglens.client.http.JsonHttpTransport;
import com.loglens.client.model.AnalysisResult;
import com.loglens.client.model.ProcessingFailure;
import com.loglens.config.application.ProcessingProperties;
import com.loglens.oracle.entity.LlErrorLog;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.net.URI;
import java.util.Collections;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class GeminiAnalysisClientTest {
    private final ProcessingProperties properties = new ProcessingProperties();
    private final ObjectMapper mapper = new ObjectMapper();
    private final JsonHttpTransport http = mock(JsonHttpTransport.class);
    private final GeminiAnalysisClient client = new GeminiAnalysisClient(properties, mapper, http);
    private LlErrorLog log;

    @BeforeEach
    void setup() throws Exception {
        properties.getAnalysis().setEnabled(true);
        properties.getAnalysis().setApiKey("fixture-only-ai-key");
        log = new LlErrorLog();
        log.setLogException(
                "java.lang.NullPointerException: missing employee\n at com.hrm.Employee.save(Employee.java:8)");
        log.setCodeEvent("fixture-event");
        log.setNameCodeAuthor("Tên riêng không gửi AI");
        log.setInfoContext("{\"private\":\"private-business-value\"}");
        when(http.post(any(), anyMap(), any(), anyInt(), anyInt())).thenReturn(response("STOP", result()));
    }

    private ObjectNode result() {
        ObjectNode value = mapper.createObjectNode();
        value.put("summary", "Thiếu dữ liệu nhân viên");
        value.put("suspectedCause", "employee có thể null");
        value.put("suggestedFix", "Kiểm tra dữ liệu trước khi truy cập");
        value.put("evidence", "Employee.java:8");
        value.put("severity", "HIGH");
        value.put("severityReason", "Chức năng bị lỗi");
        return value;
    }

    private JsonHttpTransport.Response response(String finish, JsonNode value) {
        ObjectNode response = mapper.createObjectNode();
        ObjectNode candidate = response.putArray("candidates").addObject();
        candidate.put("finishReason", finish);
        candidate.putObject("content").putArray("parts").addObject().put("text", value.toString());
        return new JsonHttpTransport.Response(200, 0, response);
    }

    @Test
    void usesRealGeminiContractWithoutSendingAuthorOrBusinessContext() {
        AnalysisResult result = client.analyze(log);
        assertThat(result.getProvider()).isEqualTo("GEMINI");
        assertThat(result.getSeverity()).isEqualTo("HIGH");
        ArgumentCaptor<JsonNode> body = ArgumentCaptor.forClass(JsonNode.class);
        verify(http).post(eq(URI.create(
                        "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.1-flash-lite:generateContent")),
                eq(Collections.singletonMap("x-goog-api-key", "fixture-only-ai-key")), body.capture(), eq(10000),
                eq(60000));
        assertThat(body.getValue().path("generationConfig").path("responseMimeType").asText()).isEqualTo(
                "application/json");
        assertThat(body.getValue().toString()).doesNotContain("fixture-only-ai-key", "Tên riêng không gửi AI",
                "private-business-value");
    }

    @Test
    void missingKeyOrUnsafeEndpointNeverMakesExternalRequest() {
        properties.getAnalysis().setApiKey("");
        assertThat(client.isReady()).isFalse();
        assertThatThrownBy(() -> client.analyze(log)).isInstanceOf(ProcessingFailure.class);
        properties.getAnalysis().setApiKey("fixture");
        properties.getAnalysis().setBaseUrl("http://external.invalid");
        assertThat(client.isReady()).isFalse();
        verifyNoInteractions(http);
    }

    @Test
    void invalidLeaseConfigurationDoesNotConsumeJobs() {
        properties.getAnalysis().setLeaseSeconds(1);
        assertThat(client.isReady()).isFalse();
    }

    @Test
    void providerQuotaIsRetryableAndErrorBodyIsNotExposed() {
        doReturn(new JsonHttpTransport.Response(429, 120,
                mapper.createObjectNode().put("error", "private error body"))).when(http)
                .post(any(), anyMap(), any(), anyInt(), anyInt());
        assertThatThrownBy(() -> client.analyze(log)).isInstanceOfSatisfying(ProcessingFailure.class, f -> {
            assertThat(f.getMessage()).isEqualTo("AI_HTTP_429");
            assertThat(f.getRetryAfterSeconds()).isEqualTo(120);
        });
    }

    @Test
    void truncatedOrInvalidModelOutputIsNotStoredAsSuccessfulAnalysis() {
        doReturn(response("MAX_TOKENS", result())).when(http).post(any(), anyMap(), any(), anyInt(), anyInt());
        assertThatThrownBy(() -> client.analyze(log)).isInstanceOf(ProcessingFailure.class);
        ObjectNode invalid = result();
        invalid.put("severity", "URGENT");
        doReturn(response("STOP", invalid)).when(http).post(any(), anyMap(), any(), anyInt(), anyInt());
        assertThatThrownBy(() -> client.analyze(log)).isInstanceOf(ProcessingFailure.class);
        invalid.remove("suggestedFix");
        doReturn(response("STOP", invalid)).when(http).post(any(), anyMap(), any(), anyInt(), anyInt());
        assertThatThrownBy(() -> client.analyze(log)).isInstanceOf(ProcessingFailure.class);
    }

    @Test
    void longInputKeepsDatabaseEvidenceAndMarksPartialAnalysis() {
        properties.getAnalysis().setMaxInputChars(1000);
        String full = "HEAD\n" + String.join("", Collections.nCopies(2000, "middle ")) + "\nTAIL";
        log.setLogException(full);
        AnalysisResult result = client.analyze(log);
        assertThat(log.getLogException()).isEqualTo(full);
        assertThat(result.getEvidence()).startsWith("Phân tích một phần log");
        ArgumentCaptor<JsonNode> body = ArgumentCaptor.forClass(JsonNode.class);
        verify(http).post(any(), anyMap(), body.capture(), anyInt(), anyInt());
        assertThat(body.getValue().toString()).contains("HEAD", "TAIL", "truncated");
    }
}
