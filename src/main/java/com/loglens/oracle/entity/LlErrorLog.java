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
import javax.persistence.Version;
import java.time.Instant;
import java.util.Locale;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "LL_ERROR_LOG", uniqueConstraints = {
        @UniqueConstraint(name = "LL_ERROR_SOURCE_UQ", columnNames = {"ID_PROJECT", "CODE_EVENT"})
})
public class LlErrorLog extends BaseEntity {

    public static final int STATUS_NEW = 1;
    public static final int STATUS_IN_PROGRESS = 2;
    public static final int STATUS_RESOLVED = 3;

    /**
     * ID tự tăng bằng sequence
     */
    @Id
    @SequenceGenerator(name = "LL_ERROR_LOG_SEQ", sequenceName = "LL_ERROR_LOG_SEQ", allocationSize = 1)
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "LL_ERROR_LOG_SEQ")
    @Column(name = "ID", nullable = false, precision = 11, scale = 0)
    private Long id;

    /**
     * ID dự án phát sinh lỗi, liên kết LL_PROJECT.ID
     */
    @Column(name = "ID_PROJECT", nullable = false, precision = 11, scale = 0)
    private Long idProject;

    /**
     * Mã lần exception do nguồn tạo; giữ nguyên mã và payload khi gửi lại
     */
    @Column(name = "CODE_EVENT", nullable = false, length = 255)
    private String codeEvent;

    /**
     * Môi trường của từng log: TEST, STAGING hoặc PRODUCTION; một dự án có cả ba loại.
     */
    @Column(name = "ENVIRONMENT", nullable = false, length = 50)
    private String environment = "TEST";

    /**
     * Tên chức năng phát sinh lỗi
     */
    @Column(name = "NAME_FUNCTION", length = 500)
    private String nameFunction;

    /**
     * ID Dev làm chức năng nếu đã đối chiếu được với LL_DEVELOPER.ID
     */
    @Column(name = "ID_CODE_AUTHOR", precision = 11, scale = 0)
    private Long idCodeAuthor;

    /**
     * Tên tác giả do nguồn cung cấp tại lúc nhận log; không do AI suy đoán
     */
    @Column(name = "NAME_CODE_AUTHOR", length = 500)
    private String nameCodeAuthor;

    /**
     * Nguồn thông tin tác giả: UNKNOWN, PRODUCER, GIT hoặc MANUAL
     */
    @Column(name = "SOURCE_CODE_AUTHOR", nullable = false, length = 50)
    private String sourceCodeAuthor = "UNKNOWN";

    /**
     * ID Dev đang đăng nhập bấm Tiếp nhận; để NULL khi lỗi mới, giữ nguyên đến khi hoàn thành.
     */
    @Column(name = "ID_ASSIGNED_DEVELOPER", precision = 11, scale = 0)
    private Long idAssignedDeveloper;

    /**
     * Tên máy chủ gửi exception
     */
    @Column(name = "HOST_SOURCE", length = 255)
    private String hostSource;

    /**
     * Phiên bản ứng dụng nguồn đang chạy
     */
    @Column(name = "VERSION_RELEASE", length = 100)
    private String versionRelease;

    /**
     * Trace ID để đối chiếu request giữa các hệ thống
     */
    @Column(name = "CODE_TRACE", length = 255)
    private String codeTrace;

    /**
     * Đường dẫn request đã loại bỏ thông tin nhạy cảm
     */
    @Column(name = "URL_REQUEST", length = 1000)
    private String urlRequest;

    /**
     * Thời gian lỗi tại nguồn, chuyển sang UTC trước khi lưu; không có thì để NULL
     */
    @Column(name = "OCCURRED_DATE")
    private Instant occurredDate;

    /**
     * Thời gian server LogLens nhận log (UTC)
     */
    @Column(name = "RECEIVED_DATE", nullable = false)
    private Instant receivedDate;

    /**
     * Tên loại exception ngoài cùng trong stack trace
     */
    @Column(name = "TYPE_EXCEPTION", length = 500)
    private String typeException;

    /**
     * Tên loại exception nguyên nhân gốc lấy từ chuỗi Caused by
     */
    @Column(name = "TYPE_ROOT_EXCEPTION", length = 500)
    private String typeRootException;

    /**
     * Nội dung thông báo exception đã che dữ liệu nhạy cảm
     */
    @Lob
    @Column(name = "MESSAGE_EXCEPTION", columnDefinition = "CLOB")
    private String messageException;

    /**
     * Tên class liên quan lấy từ stack trace
     */
    @Column(name = "NAME_CLASS", length = 500)
    private String nameClass;

    /**
     * Tên hàm liên quan lấy từ stack trace
     */
    @Column(name = "NAME_METHOD", length = 500)
    private String nameMethod;

    /**
     * Tên file source lấy từ stack trace
     */
    @Column(name = "NAME_FILE", length = 500)
    private String nameFile;

    /**
     * Số dòng code lấy từ stack trace; không xác định thì để NULL
     */
    @Column(name = "LINE_NUMBER", precision = 11, scale = 0)
    private Long lineNumber;

    /**
     * Toàn bộ stack trace đã che dữ liệu nhạy cảm, giữ đầy đủ nội dung được chấp nhận
     */
    @Lob
    @Column(name = "LOG_EXCEPTION", nullable = false, columnDefinition = "CLOB")
    private String logException;

    /**
     * Thông tin bổ sung dạng JSON đã che dữ liệu nhạy cảm, backend kiểm tra định dạng
     */
    @Lob
    @Column(name = "INFO_CONTEXT", columnDefinition = "CLOB")
    private String infoContext;

    /**
     * SHA-256 dạng 64 ký tự hex chữ thường của payload đã chuẩn hóa, phát hiện gửi lại khác nội dung
     */
    @Column(name = "KEY_HASH", nullable = false, length = 255)
    private String keyHash;

    /**
     * Trạng thái Dev xử lý lỗi:; 1 - Chưa xử lý; 2 - Đang xử lý; 3 - Đã xử lý
     */
    @Column(name = "STATUS", nullable = false, precision = 4, scale = 0)
    private Integer status = 1;

    /**
     * Thời gian Dev nhận việc đánh dấu hoàn thành (UTC), chỉ điền khi STATUS = 3.
     */
    @Column(name = "RESOLVED_DATE")
    private Instant resolvedDate;

    /**
     * Ghi chú xử lý bằng văn bản của Dev tiếp nhận lỗi; lưu CLOB, không bắt buộc JSON.
     */
    @Lob
    @Column(name = "NOTE_RESOLUTION", columnDefinition = "CLOB")
    private String noteResolution;

    /**
     * Metadata JSON của các ảnh ghi chú; file nhị phân lưu trong thư mục dữ liệu riêng của server.
     */
    @Lob
    @Column(name = "NOTE_IMAGES", columnDefinition = "CLOB")
    private String noteImages;

    /**
     * Dữ liệu minh họa: 0 - Log thật; 1 - Log demo
     */
    @Column(name = "IS_SIMULATED", nullable = false, precision = 4, scale = 0)
    private Integer isSimulated = 0;

    /**
     * Phiên bản bản ghi phục vụ optimistic locking
     */
    @Version
    @Column(name = "VERSION_NO", nullable = false, precision = 11, scale = 0)
    private Long versionNo;

    /**
     * Phiên bản đồng bộ app: max(epoch milliseconds hiện tại, giá trị cũ + 1)
     */
    @Column(name = "MODIFIED_EPOCH_MS", nullable = false, precision = 19, scale = 0)
    private Long modifiedEpochMs;

    /**
     * Thời điểm bắt đầu trạng thái hiện tại (UTC); log lặp và ghi chú không đổi mốc này.
     */
    @Column(name = "STATUS_CHANGED_DATE")
    private Instant statusChangedDate;
    /**
     * Lần nhắc xử lý gần nhất trong giai đoạn hiện tại (UTC), chặn gửi dồn.
     */
    @Column(name = "REMINDER_DATE")
    private Instant reminderDate;

    /**
     * Lần gần nhất đã phát cảnh báo tăng đột biến (UTC), dùng chặn spam nhiều backend.
     */
    @Column(name = "SPIKE_ALERT_DATE")
    private Instant spikeAlertDate;

    /**
     * ID sự cố đã hoàn thành gần nhất mà lỗi hiện tại tái diễn; không tạo khóa ngoại.
     */
    @Column(name = "ID_PREVIOUS_LOG", precision = 11, scale = 0)
    private Long idPreviousLog;

    /**
     * Nhận diện cùng lỗi theo ngữ cảnh và code; khác KEY_HASH của payload nguyên vẹn.
     */
    @Column(name = "FINGERPRINT", length = 64)
    private String fingerprint;
    /**
     * Tổng số eventId khác nhau đã nhận cho sự cố này; retry không tăng.
     */
    @Column(name = "OCCURRENCE_COUNT", nullable = false, precision = 19, scale = 0)
    private Long occurrenceCount = 1L;
    @Column(name = "LAST_OCCURRED_DATE")
    private Instant lastOccurredDate;
    @Column(name = "LAST_RECEIVED_DATE")
    private Instant lastReceivedDate;
    @Column(name = "DEDUPE_UNTIL_DATE")
    private Instant dedupeUntilDate;
    /**
     * yyyy-MM của thời điểm nguồn theo múi giờ thống kê; không gộp xuyên tháng.
     */
    @Column(name = "DEDUPE_PERIOD", length = 7)
    private String dedupePeriod;

    public static final String ENV_TEST = "TEST";
    public static final String ENV_STAGING = "STAGING";
    public static final String ENV_PRODUCTION = "PRODUCTION";

    public static String normalizeEnvironment(String value) {
        if (value == null) {
            throw new IllegalArgumentException("Environment is required");
        }
        String normalized = value.trim().toUpperCase(Locale.ROOT);
        if ("PROD".equals(normalized) || "PRO".equals(normalized)) {
            normalized = ENV_PRODUCTION;
        }
        if (!ENV_TEST.equals(normalized) && !ENV_STAGING.equals(normalized) && !ENV_PRODUCTION.equals(normalized)) {
            throw new IllegalArgumentException("Environment must be TEST, STAGING or PRODUCTION");
        }
        return normalized;
    }

    public void setEnvironment(String environment) {
        this.environment = normalizeEnvironment(environment);
    }

    @PrePersist
    private void initializeForInsert() {
        environment = normalizeEnvironment(environment);
        Instant now = Instant.now();
        if (receivedDate == null) {
            receivedDate = now;
        }
        if (statusChangedDate == null) statusChangedDate = receivedDate;
        if (versionNo == null) {
            versionNo = 1L;
        }
        if (modifiedEpochMs == null) {
            modifiedEpochMs = System.currentTimeMillis();
        }
    }

    @PreUpdate
    private void advanceSyncVersion() {
        environment = normalizeEnvironment(environment);
        long now = System.currentTimeMillis();
        modifiedEpochMs = modifiedEpochMs == null ? now : Math.max(now, modifiedEpochMs + 1);
    }
}
