package com.loglens;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.loglens.config.application.GlobalExceptionHandler;
import com.loglens.config.authentication.IngestAuthorizer;
import com.loglens.config.exception.IngestException;
import com.loglens.controller.IncidentReadController;
import com.loglens.oracle.dao.IncidentReadDao;
import com.loglens.oracle.entity.LlAiAnalysis;
import com.loglens.oracle.entity.LlAnalysisJob;
import com.loglens.oracle.entity.LlDeveloper;
import com.loglens.oracle.entity.LlErrorLog;
import com.loglens.oracle.entity.LlProject;
import com.loglens.service.incident.impl.IncidentReadServiceImpl;
import com.loglens.service.incident.IncidentReadService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import javax.persistence.EntityManager;
import javax.persistence.TypedQuery;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Projections and HTTP routing are tested with EntityManager doubles; no SQL is executed.
 */
class IncidentReadServiceTest {
    private final EntityManager em = mock(EntityManager.class);
    private final TypedQuery<Object[]> query = mock(TypedQuery.class, RETURNS_SELF);
    private final ObjectMapper mapper = new ObjectMapper();
    private final IncidentReadService reads = new IncidentReadServiceImpl(new IncidentReadDao(em), mapper);

    @BeforeEach
    void setup() {
        when(em.createQuery(anyString(), eq(Object[].class))).thenReturn(query);
        when(query.getResultList()).thenReturn(Collections.emptyList());
    }

    private Object[] preview(long id, String summary, String severity) {
        Instant time = Instant.parse("2026-12-14T03:30:00Z");
        return new Object[]{id, "PRODUCTION", "Lưu hồ sơ", "Dev nguồn", "PRODUCER", "hrm-api-01", "1.0", time, time, time, time, time.toEpochMilli(), "java.lang.NullPointerException", 1, 0, "HRM", null, summary, severity, 10L,
                summary == null ? "PENDING" : "SUCCEEDED"};
    }

    @Test
    void previewUsesCursorAndAuthoritativeSeverityWithoutLoadingFullStack() {
        when(query.getResultList()).thenReturn(
                Arrays.asList(preview(30, "Thiếu dữ liệu", "HIGH"), preview(29, "Lỗi khác", "LOW"),
                        preview(28, "Lỗi tiếp", "MEDIUM")));
        ObjectNode result = reads.list(2, null, "HRM", "pro", 1000L, 2000L);
        assertThat(result.path("incidents").size()).isEqualTo(2);
        assertThat(result.path("nextCursor").asText()).isEqualTo("29");
        assertThat(result.path("incidents").get(0).path("previewOnly").asBoolean()).isTrue();
        assertThat(result.path("incidents").get(0).path("analysis").path("severity").asText()).isEqualTo("HIGH");
        verify(query).setMaxResults(3);
        verify(query).setParameter("environment", "PRODUCTION");
        verify(query).setParameter("fromDate", Instant.ofEpochMilli(1000));
        verify(em).createQuery(argThat(sql -> !sql.contains("e.logException") && sql.contains("order by e.id desc")),
                eq(Object[].class));
    }

    @Test
    void analyzedOnlyFiltersForPersistedAiResultsInsteadOfPendingOrRules() {
        reads.list(20, null, null, null, null, null, true);
        verify(em).createQuery(argThat(sql -> sql.contains("a.id is not null and a.engine='AI'")), eq(Object[].class));
    }

    @Test
    void pendingDetailHasNoFabricatedModelOrAnalysisTime() {
        LlErrorLog log = new LlErrorLog();
        log.setId(31L);
        log.setIdProject(10L);
        log.setLogException("Exception evidence");
        LlAnalysisJob job = new LlAnalysisJob();
        job.setStatus("PROCESSING");
        when(query.getResultList()).thenReturn(Collections.singletonList(new Object[]{log, null, null, null, job}));
        ObjectNode detail = reads.detail(31L);
        assertThat(detail.path("analysisStatus").asText()).isEqualTo("PROCESSING");
        assertThat(detail.path("analysis").path("model").isNull()).isTrue();
        assertThat(detail.path("analysis").path("analyzedAt").isNull()).isTrue();
    }

    @Test
    void pendingPreviewDoesNotInventDiagnosisOrSeverity() {
        when(query.getResultList()).thenReturn(Collections.singletonList(preview(30, null, null)));
        JsonNode row = reads.list(100, "31", null, null, null, null).path("incidents").get(0);
        assertThat(row.path("diagnosisEngine").asText()).isEqualTo("PENDING");
        assertThat(row.path("analysis").path("severity").asText()).isEqualTo("UNKNOWN");
        assertThat(row.path("occurrences").asInt()).isEqualTo(1);
        verify(query).setParameter("before", 31L);
    }

    @Test
    void detailReturnsFullEvidenceAndModelResultWithoutExposingDeveloperSecrets() {
        LlErrorLog log = new LlErrorLog();
        log.setId(30L);
        log.setIdProject(10L);
        log.setEnvironment("PRODUCTION");
        log.setLogException("java.lang.NullPointerException\n at com.hrm.Employee.save(Employee.java:128)");
        log.setNameClass("com.hrm.Employee");
        log.setNameMethod("save");
        log.setNameFile("Employee.java");
        log.setLineNumber(128L);
        log.setReceivedDate(Instant.parse("2026-12-14T03:30:00Z"));
        LlAiAnalysis analysis = new LlAiAnalysis();
        analysis.setSummary("Thiếu dữ liệu");
        analysis.setSuspectedCause("employee có thể null");
        analysis.setSuggestedFix("Kiểm tra dữ liệu");
        analysis.setEvidence("Employee.java:128");
        analysis.setSeverity("HIGH");
        analysis.setSeverityReason("Không lưu được hồ sơ");
        analysis.setProvider("GEMINI");
        analysis.setId(88L);
        analysis.setNameModel("fixture-ai-model");
        analysis.setAnalyzedDate(Instant.parse("2026-12-14T03:31:00Z"));
        analysis.setDurationMs(1200L);
        LlProject project = new LlProject();
        project.setCodeProject("HRM");
        LlDeveloper dev = new LlDeveloper();
        dev.setNameDeveloper("Dev xử lý");
        dev.setPasswordHash("fixture-private-hash");
        dev.setFcmToken("fixture-private-token");
        when(query.getResultList()).thenReturn(
                Collections.singletonList(new Object[]{log, analysis, project, dev, null}));
        ObjectNode result = reads.detail(30L);
        assertThat(result.path("analysis").path("model").asText()).isEqualTo("fixture-ai-model");
        assertThat(result.path("analysis").path("analyzedAt").asLong()).isEqualTo(
                Instant.parse("2026-12-14T03:31:00Z").toEpochMilli());
        assertThat(result.path("previewOnly").asBoolean()).isFalse();
        assertThat(result.path("log").asText()).isEqualTo(log.getLogException());
        assertThat(result.path("analysis").path("cause").asText()).isEqualTo(analysis.getSuspectedCause());
        assertThat(result.path("codeLocation").path("line").asLong()).isEqualTo(128);
        assertThat(result.toString()).doesNotContain("fixture-private-hash", "fixture-private-token");
    }

    @Test
    void invalidPaginationAndTimeFiltersAre400BeforeAnyQuery() {
        assertThatThrownBy(() -> reads.list(101, null, null, null, null, null)).isInstanceOf(IngestException.class);
        assertThatThrownBy(() -> reads.list(1, "not-an-id", null, null, null, null)).isInstanceOf(
                IngestException.class);
        assertThatThrownBy(() -> reads.list(1, null, null, null, 200L, 100L)).isInstanceOf(IngestException.class);
        assertThatThrownBy(() -> reads.list(1, null, null, null, Long.MAX_VALUE, null)).isInstanceOf(
                IngestException.class);
        verify(em, never()).createQuery(anyString(), eq(Object[].class));
    }

    @Test
    void missingDetailIs404() {
        assertThatThrownBy(() -> reads.detail(99L)).isInstanceOfSatisfying(IngestException.class,
                e -> assertThat(e.getCode()).isEqualTo("INCIDENT_NOT_FOUND"));
    }

    @Test
    void mobileBearerHeaderIsAcceptedButUnauthorizedCallsNeverQueryDatabase() throws Exception {
        IncidentReadService service = mock(IncidentReadService.class);
        ObjectNode page = mapper.createObjectNode();
        page.putArray("incidents");
        page.putNull("nextCursor");
        when(service.list(anyInt(), any(), any(), any(), any(), any(), anyBoolean())).thenReturn(page);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(
                        new IncidentReadController(service, new IngestAuthorizer("fixture-service-key")))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setMessageConverters(new MappingJackson2HttpMessageConverter(mapper)).build();
        mvc.perform(get("/incidents").header("Authorization", "Bearer fixture-service-key")).andExpect(status().isOk())
                .andExpect(jsonPath("$.incidents").isArray());
        clearInvocations(service);
        mvc.perform(get("/incidents").header("Authorization", "Bearer invalid-fixture-key"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }
}
