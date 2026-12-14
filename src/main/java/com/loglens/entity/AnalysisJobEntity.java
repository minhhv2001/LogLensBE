package com.loglens.entity;

import java.time.Instant;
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

@Entity
@Table(name = "LL_ANALYSIS_JOB", uniqueConstraints = {
        @UniqueConstraint(name = "LL_JOB_LOG_UQ", columnNames = {"ID_LOG"})
})
@SequenceGenerator(name = "LL_ANALYSIS_JOB_GEN", sequenceName = "LL_ANALYSIS_JOB_SEQ", allocationSize = 1)
public class AnalysisJobEntity extends BaseEntity {

    public static final String PENDING = "PENDING";
    public static final String PROCESSING = "PROCESSING";
    public static final String RETRY_WAIT = "RETRY_WAIT";
    public static final String SUCCEEDED = "SUCCEEDED";
    public static final String DEAD = "DEAD";

    /** ID tự tăng bằng sequence */
    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "LL_ANALYSIS_JOB_GEN")
    @Column(name = "ID", nullable = false, precision = 11, scale = 0)
    private Long id;

    /** ID log cần phân tích, liên kết LL_ERROR_LOG.ID; mỗi log có một job */
    @Column(name = "ID_LOG", nullable = false, precision = 11, scale = 0)
    private Long idLog;

    /** Trạng thái AI:; PENDING - Chờ phân tích; PROCESSING - Đang phân tích; RETRY_WAIT - Chờ thử lại; SUCCEEDED - Đã lưu kết quả; DEAD - Hết số lần thử */
    @Column(name = "STATUS", nullable = false, length = 50)
    private String status = "PENDING";

    /** Số lần worker đã nhận job để chạy */
    @Column(name = "COUNT_ATTEMPT", nullable = false, precision = 4, scale = 0)
    private Integer countAttempt = 0;

    /** Số lần thử tối đa được phép */
    @Column(name = "MAX_ATTEMPT", nullable = false, precision = 4, scale = 0)
    private Integer maxAttempt = 5;

    /** Thời gian sớm nhất được nhận job (UTC) */
    @Column(name = "READY_DATE", nullable = false)
    private Instant readyDate;

    /** Mã worker đang giữ job */
    @Column(name = "LOCKED_BY", length = 100)
    private String lockedBy;

    /** Token lease chống worker cũ ghi kết quả sau khi mất quyền xử lý */
    @Column(name = "LOCK_TOKEN", length = 255)
    private String lockToken;

    /** Thời gian worker giữ job (UTC) */
    @Column(name = "LOCKED_DATE")
    private Instant lockedDate;

    /** Thời gian lease hết hiệu lực (UTC) */
    @Column(name = "LOCK_EXPIRED_DATE")
    private Instant lockExpiredDate;

    /** Lỗi xử lý gần nhất của worker hoặc AI */
    @Lob
    @Column(name = "LAST_ERROR", columnDefinition = "CLOB")
    private String lastError;

    /** Thời gian job hoàn tất hoặc hết số lần thử (UTC) */
    @Column(name = "FINISHED_DATE")
    private Instant finishedDate;

    @PrePersist
    private void initializeForInsert() {
        Instant now = Instant.now();
        if (readyDate == null) {
            readyDate = now;
        }
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getIdLog() {
        return idLog;
    }

    public void setIdLog(Long idLog) {
        this.idLog = idLog;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Integer getCountAttempt() {
        return countAttempt;
    }

    public void setCountAttempt(Integer countAttempt) {
        this.countAttempt = countAttempt;
    }

    public Integer getMaxAttempt() {
        return maxAttempt;
    }

    public void setMaxAttempt(Integer maxAttempt) {
        this.maxAttempt = maxAttempt;
    }

    public Instant getReadyDate() {
        return readyDate;
    }

    public void setReadyDate(Instant readyDate) {
        this.readyDate = readyDate;
    }

    public String getLockedBy() {
        return lockedBy;
    }

    public void setLockedBy(String lockedBy) {
        this.lockedBy = lockedBy;
    }

    public String getLockToken() {
        return lockToken;
    }

    public void setLockToken(String lockToken) {
        this.lockToken = lockToken;
    }

    public Instant getLockedDate() {
        return lockedDate;
    }

    public void setLockedDate(Instant lockedDate) {
        this.lockedDate = lockedDate;
    }

    public Instant getLockExpiredDate() {
        return lockExpiredDate;
    }

    public void setLockExpiredDate(Instant lockExpiredDate) {
        this.lockExpiredDate = lockExpiredDate;
    }

    public String getLastError() {
        return lastError;
    }

    public void setLastError(String lastError) {
        this.lastError = lastError;
    }

    public Instant getFinishedDate() {
        return finishedDate;
    }

    public void setFinishedDate(Instant finishedDate) {
        this.finishedDate = finishedDate;
    }
}
