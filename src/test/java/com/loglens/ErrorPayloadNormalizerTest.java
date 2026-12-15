package com.loglens;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.loglens.config.exception.IngestException;
import com.loglens.oracle.entity.LlErrorLog;
import com.loglens.service.ingest.ErrorPayloadNormalizer;
import com.loglens.service.ingest.model.request.ErrorIngestRequest;
import com.loglens.util.LogRedactor;
import com.loglens.util.StackTraceFacts;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Collections;

import static org.assertj.core.api.Assertions.*;

/**
 * Pure Java only: no Spring application, JDBC driver or database is started.
 */
class ErrorPayloadNormalizerTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private final ErrorPayloadNormalizer normalizer = new ErrorPayloadNormalizer(mapper);

    static ErrorIngestRequest request() {
        ErrorIngestRequest request = new ErrorIngestRequest();
        request.setEventId("hrm-source-1");
        request.setProject(" hrm ");
        request.setEnvironment("pro");
        request.setOccurredAt("2026-12-14T10:30:00.123456789+07:00");
        request.setFunctionName("Lưu hồ sơ nhân viên");
        request.setCodeAuthor("Nguyễn Văn A");
        request.setStackTrace(
                "java.lang.IllegalStateException: Không lưu được\n\tat com.imedia.hrm.EmployeeController.save(EmployeeController.java:45)\n"
                        +
                        "Caused by: java.lang.NullPointerException: employee is null\n\tat com.imedia.hrm.EmployeeService.save(EmployeeService.java:128)\n");
        return request;
    }

    @Test
    void normalizesUtcProvenanceAndDeepestCauseWithoutAssigningDeveloper() {
        LlErrorLog log = normalizer.normalize(request()).log;
        assertThat(log.getEnvironment()).isEqualTo("PRODUCTION");
        assertThat(log.getOccurredDate()).isEqualTo(Instant.parse("2026-12-14T03:30:00.123456Z"));
        assertThat(log.getSourceCodeAuthor()).isEqualTo("PRODUCER");
        assertThat(log.getIdCodeAuthor()).isNull();
        assertThat(log.getIdAssignedDeveloper()).isNull();
        assertThat(log.getNameCodeAuthor()).isEqualTo("Nguyễn Văn A");
        assertThat(log.getTypeException()).isEqualTo("java.lang.IllegalStateException");
        assertThat(log.getTypeRootException()).isEqualTo("java.lang.NullPointerException");
        assertThat(log.getNameClass()).isEqualTo("com.imedia.hrm.EmployeeService");
        assertThat(log.getNameMethod()).isEqualTo("save");
        assertThat(log.getNameFile()).isEqualTo("EmployeeService.java");
        assertThat(log.getLineNumber()).isEqualTo(128);
        assertThat(log.getStatus()).isEqualTo(1);
        assertThat(log.getIsSimulated()).isZero();
        assertThat(log.getKeyHash()).matches("[a-f0-9]{64}");
    }

    @Test
    void acceptsUnknownAuthorAndNonJavaEvidenceWithoutInventingSourceLocation() {
        ErrorIngestRequest request = request();
        request.setCodeAuthor(" ");
        request.setStackTrace("HTTP 502 khi gọi hệ thống khác");
        LlErrorLog log = normalizer.normalize(request).log;
        assertThat(log.getNameCodeAuthor()).isNull();
        assertThat(log.getSourceCodeAuthor()).isEqualTo("UNKNOWN");
        assertThat(log.getNameClass()).isNull();
        assertThat(log.getTypeException()).isNull();
        assertThat(log.getLogException()).isEqualTo(request.getStackTrace());
    }

    @Test
    void stableHashAcrossContextKeyOrderOffsetAliasesAndWindowsNewlines() throws Exception {
        ErrorIngestRequest first = request(), second = request();
        first.setContext((ObjectNode) mapper.readTree("{\"b\":2,\"a\":{\"z\":1,\"x\":2}}"));
        second.setContext((ObjectNode) mapper.readTree("{\"a\":{\"x\":2,\"z\":1},\"b\":2}"));
        second.setEnvironment("PRODUCTION");
        second.setProject("HRM");
        second.setOccurredAt("2026-12-14T03:30:00.123456Z");
        second.setStackTrace(first.getStackTrace().replace("\n", "\r\n"));
        assertThat(normalizer.normalize(first).log.getKeyHash()).isEqualTo(
                normalizer.normalize(second).log.getKeyHash());
        second.setCodeAuthor("Một tác giả khác");
        assertThat(normalizer.normalize(first).log.getKeyHash()).isNotEqualTo(
                normalizer.normalize(second).log.getKeyHash());
    }

    @Test
    void masksCommonCredentialsRecursivelyAndDiscardsQueryString() throws Exception {
        ErrorIngestRequest request = request();
        request.setStackTrace(request.getStackTrace() +
                "Authorization: Bearer test-visible-token\npassword=testing-password api_key=testing-key\nCookie: session=testing-cookie\nhttps://test-user:testing-url-pass@example.invalid/path\njdbc:oracle:thin:test-user/testing-jdbc-pass@db.invalid\nexample@example.invalid");
        request.setContext((ObjectNode) mapper.readTree(
                "{\"accessToken\":\"testing-context-token\",\"nested\":{\"db.password\":\"testing-db-pass\"},\"rows\":[{\"message\":\"token=testing-array-token\"}]}"));
        request.setRequestPath("https://test-user:testing-pass@hrm.invalid/employees/12?token=testing-query#fragment");
        LlErrorLog log = normalizer.normalize(request).log;
        assertThat(log.getLogException()).doesNotContain("test-visible-token", "testing-password", "testing-key",
                "testing-cookie", "testing-url-pass", "testing-jdbc-pass", "example@example.invalid");
        assertThat(log.getInfoContext()).doesNotContain("testing-context-token", "testing-db-pass",
                "testing-array-token");
        assertThat(log.getUrlRequest()).isEqualTo("/employees/12");
        assertThat(mapper.readTree(log.getInfoContext()).get("accessToken").asText()).isEqualTo("[REDACTED]");
        assertThat(LogRedactor.redact("password='test with spaces' secret=plain")).doesNotContain("test with spaces",
                "plain");
    }

    @Test
    void keepsClobSizedStackTraceWithoutTruncation() {
        ErrorIngestRequest request = request();
        String stack = request.getStackTrace() +
                String.join("", Collections.nCopies(4000, "\tat com.imedia.hrm.LongJob.run(LongJob.java:12)\n"));
        request.setStackTrace(stack);
        assertThat(normalizer.normalize(request).log.getLogException()).isEqualTo(stack).hasSizeGreaterThan(64000);
    }

    @Test
    void rejectsInvalidTimeEnvironmentProjectAndContextNesting() {
        ErrorIngestRequest request = request();
        request.setOccurredAt("2026-12-14T10:30:00");
        assertThatThrownBy(() -> normalizer.normalize(request)).isInstanceOf(IngestException.class);
        request.setOccurredAt("2026-12-14T10:30:00Z");
        request.setEnvironment("DEVELOPMENT");
        assertThatThrownBy(() -> normalizer.normalize(request)).isInstanceOf(IngestException.class);
        request.setEnvironment("test");
        request.setProject(" ");
        assertThatThrownBy(() -> normalizer.normalize(request)).isInstanceOf(IngestException.class);
        request.setProject("HRM");
        ObjectNode root = mapper.createObjectNode(), cursor = root;
        for (int n = 0; n < 25; n++) cursor = cursor.putObject("nested");
        request.setContext(root);
        assertThatThrownBy(() -> normalizer.normalize(request)).isInstanceOf(IngestException.class);
    }

    @Test
    void suppressedCauseDoesNotReplaceMainCauseAndNativeFrameHasNoLine() {
        StackTraceFacts facts = StackTraceFacts.parse(
                "java.lang.IllegalStateException: main\n\tat com.imedia.Main.run(Main.java:7)\n\tSuppressed: java.lang.RuntimeException: other\n\tCaused by: java.lang.IllegalArgumentException: suppressed\n\t\tat other.Source.go(Source.java:99)\nCaused by: java.lang.OutOfMemoryError: main cause\n\tat java.base/java.lang.Thread.run(Native Method)");
        assertThat(facts.getRootExceptionType()).isEqualTo("java.lang.OutOfMemoryError");
        assertThat(facts.getClassName()).isEqualTo("java.lang.Thread");
        assertThat(facts.getLineNumber()).isNull();
        assertThat(facts.getFileName()).isNull();
    }
}
