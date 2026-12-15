package com.loglens.oracle.entity;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.Lob;
import javax.persistence.PrePersist;
import javax.persistence.PreUpdate;
import javax.persistence.SequenceGenerator;
import javax.persistence.Table;
import javax.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.Locale;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "LL_AI_ANALYSIS", uniqueConstraints = {
        @UniqueConstraint(name = "LL_AI_LOG_UQ", columnNames = {"ID_LOG"})
})
public class LlAiAnalysis extends BaseEntity {

    /**
     * ID tự tăng bằng sequence
     */
    @Id
    @SequenceGenerator(name = "LL_AI_ANALYSIS_SEQ", sequenceName = "LL_AI_ANALYSIS_SEQ", allocationSize = 1)
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "LL_AI_ANALYSIS_SEQ")
    @Column(name = "ID", nullable = false, precision = 11, scale = 0)
    private Long id;

    /**
     * ID log đã có job phân tích; mỗi log tối đa một kết quả hiện tại
     */
    @Column(name = "ID_LOG", nullable = false, precision = 11, scale = 0)
    private Long idLog;

    /**
     * Tóm tắt lỗi bằng tiếng Việt
     */
    @Lob
    @Column(name = "SUMMARY", nullable = false, columnDefinition = "CLOB")
    private String summary;

    /**
     * Nguyên nhân nghi vấn do AI phân tích, cần Dev xác minh
     */
    @Lob
    @Column(name = "SUSPECTED_CAUSE", nullable = false, columnDefinition = "CLOB")
    private String suspectedCause;

    /**
     * Hướng kiểm tra và gợi ý cách sửa lỗi
     */
    @Lob
    @Column(name = "SUGGESTED_FIX", nullable = false, columnDefinition = "CLOB")
    private String suggestedFix;

    /**
     * Bằng chứng từ log hỗ trợ chẩn đoán
     */
    @Lob
    @Column(name = "EVIDENCE", columnDefinition = "CLOB")
    private String evidence;

    /**
     * Nguồn phân tích: AI - Mô hình AI; RULES - Quy tắc; FALLBACK - Dự phòng
     */
    @Column(name = "ENGINE", nullable = false, length = 50)
    private String engine = "AI";

    /**
     * Nhà cung cấp mô hình AI
     */
    @Column(name = "PROVIDER", length = 100)
    private String provider;

    /**
     * Tên mô hình được sử dụng
     */
    @Column(name = "NAME_MODEL", length = 255)
    private String nameModel;

    /**
     * Thời gian phân tích tính bằng milliseconds
     */
    @Column(name = "DURATION_MS", nullable = false, precision = 16, scale = 0)
    private Long durationMs;

    /**
     * Ngày có kết quả phân tích hiện tại (UTC)
     */
    @Column(name = "ANALYZED_DATE", nullable = false)
    private Instant analyzedDate;

    public static final String SEVERITY_CRITICAL = "CRITICAL";
    public static final String SEVERITY_HIGH = "HIGH";
    public static final String SEVERITY_MEDIUM = "MEDIUM";
    public static final String SEVERITY_LOW = "LOW";
    public static final String SEVERITY_UNKNOWN = "UNKNOWN";

    /**
     * Mức độ AI đánh giá; UNKNOWN là chưa đủ thông tin, không tự gán thành lỗi trung bình.
     */
    @Column(name = "SEVERITY", nullable = false, length = 50)
    private String severity = SEVERITY_UNKNOWN;

    /**
     * Lý do đánh giá mức độ nghiêm trọng, lưu văn bản dài.
     */
    @Lob
    @Column(name = "SEVERITY_REASON", columnDefinition = "CLOB")
    private String severityReason;

    public static String normalizeSeverity(String value) {
        if (value == null || value.trim().isEmpty()) {
            return SEVERITY_UNKNOWN;
        }
        String normalized = value.trim().toUpperCase(Locale.ROOT);
        if (!SEVERITY_CRITICAL.equals(normalized) && !SEVERITY_HIGH.equals(normalized)
                && !SEVERITY_MEDIUM.equals(normalized) && !SEVERITY_LOW.equals(normalized)
                && !SEVERITY_UNKNOWN.equals(normalized)) {
            throw new IllegalArgumentException("Severity must be CRITICAL, HIGH, MEDIUM, LOW or UNKNOWN");
        }
        return normalized;
    }

    public void setSeverity(String severity) {
        this.severity = normalizeSeverity(severity);
    }

    @PreUpdate
    private void normalizeClassification() {
        severity = normalizeSeverity(severity);
    }

    @PrePersist
    private void initializeForInsert() {
        severity = normalizeSeverity(severity);
        Instant now = Instant.now();
        if (analyzedDate == null) {
            analyzedDate = now;
        }
    }
}
