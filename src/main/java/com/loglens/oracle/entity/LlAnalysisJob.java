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
import javax.persistence.SequenceGenerator;
import javax.persistence.Table;
import javax.persistence.UniqueConstraint;
import java.time.Instant;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "LL_ANALYSIS_JOB", uniqueConstraints = {
        @UniqueConstraint(name = "LL_JOB_LOG_UQ", columnNames = {"ID_LOG"})
})
public class LlAnalysisJob extends BaseEntity {

    public static final String PENDING = "PENDING";
    public static final String PROCESSING = "PROCESSING";
    public static final String RETRY_WAIT = "RETRY_WAIT";
    public static final String SUCCEEDED = "SUCCEEDED";
    public static final String DEAD = "DEAD";

    /**
     * ID tự tăng bằng sequence
     */
    @Id
    @SequenceGenerator(name = "LL_ANALYSIS_JOB_SEQ", sequenceName = "LL_ANALYSIS_JOB_SEQ", allocationSize = 1)
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "LL_ANALYSIS_JOB_SEQ")
    @Column(name = "ID", nullable = false, precision = 11, scale = 0)
    private Long id;

    /**
     * ID log cần phân tích, liên kết LL_ERROR_LOG.ID; mỗi log có một job
     */
    @Column(name = "ID_LOG", nullable = false, precision = 11, scale = 0)
    private Long idLog;

    /**
     * Trạng thái AI:; PENDING - Chờ phân tích; PROCESSING - Đang phân tích; RETRY_WAIT - Chờ thử lại; SUCCEEDED - Đã lưu kết quả; DEAD - Hết số lần thử
     */
    @Column(name = "STATUS", nullable = false, length = 50)
    private String status = "PENDING";

    /**
     * Số lần worker đã nhận job để chạy
     */
    @Column(name = "COUNT_ATTEMPT", nullable = false, precision = 4, scale = 0)
    private Integer countAttempt = 0;

    /**
     * Số lần thử tối đa được phép
     */
    @Column(name = "MAX_ATTEMPT", nullable = false, precision = 4, scale = 0)
    private Integer maxAttempt = 5;

    /**
     * Thời gian sớm nhất được nhận job (UTC)
     */
    @Column(name = "READY_DATE", nullable = false)
    private Instant readyDate;

    /**
     * Mã worker đang giữ job
     */
    @Column(name = "LOCKED_BY", length = 100)
    private String lockedBy;

    /**
     * Token lease chống worker cũ ghi kết quả sau khi mất quyền xử lý
     */
    @Column(name = "LOCK_TOKEN", length = 255)
    private String lockToken;

    /**
     * Thời gian worker giữ job (UTC)
     */
    @Column(name = "LOCKED_DATE")
    private Instant lockedDate;

    /**
     * Thời gian lease hết hiệu lực (UTC)
     */
    @Column(name = "LOCK_EXPIRED_DATE")
    private Instant lockExpiredDate;

    /**
     * Lỗi xử lý gần nhất của worker hoặc AI
     */
    @Lob
    @Column(name = "LAST_ERROR", columnDefinition = "CLOB")
    private String lastError;

    /**
     * Thời gian job hoàn tất hoặc hết số lần thử (UTC)
     */
    @Column(name = "FINISHED_DATE")
    private Instant finishedDate;

    @PrePersist
    private void initializeForInsert() {
        Instant now = Instant.now();
        if (readyDate == null) {
            readyDate = now;
        }
    }
}
