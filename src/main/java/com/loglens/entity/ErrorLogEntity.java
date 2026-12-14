package com.loglens.entity;

import java.time.Instant;
import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.Lob;
import javax.persistence.PrePersist;
import javax.persistence.PreUpdate;
import javax.persistence.Version;
import javax.persistence.SequenceGenerator;
import javax.persistence.Table;
import javax.persistence.UniqueConstraint;

@Entity
@Table(name = "LL_ERROR_LOG", uniqueConstraints = {
        @UniqueConstraint(name = "LL_ERROR_SOURCE_UQ", columnNames = {"ID_PROJECT", "CODE_EVENT"})
})
@SequenceGenerator(name = "LL_ERROR_LOG_GEN", sequenceName = "LL_ERROR_LOG_SEQ", allocationSize = 1)
public class ErrorLogEntity extends BaseEntity {

    public static final int STATUS_NEW = 1;
    public static final int STATUS_IN_PROGRESS = 2;
    public static final int STATUS_RESOLVED = 3;

    /** ID tự tăng bằng sequence */
    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "LL_ERROR_LOG_GEN")
    @Column(name = "ID", nullable = false, precision = 11, scale = 0)
    private Long id;

    /** ID dự án phát sinh lỗi, liên kết LL_PROJECT.ID */
    @Column(name = "ID_PROJECT", nullable = false, precision = 11, scale = 0)
    private Long idProject;

    /** Mã lần exception do nguồn tạo; giữ nguyên mã và payload khi gửi lại */
    @Column(name = "CODE_EVENT", nullable = false, length = 255)
    private String codeEvent;

    /** Môi trường phát sinh: TEST - Máy test; PROD - Production */
    @Column(name = "ENVIRONMENT", nullable = false, length = 50)
    private String environment = "TEST";

    /** Tên chức năng phát sinh lỗi */
    @Column(name = "NAME_FUNCTION", length = 500)
    private String nameFunction;

    /** ID Dev làm chức năng nếu đã đối chiếu được với LL_DEVELOPER.ID */
    @Column(name = "ID_CODE_AUTHOR", precision = 11, scale = 0)
    private Long idCodeAuthor;

    /** Tên tác giả do nguồn cung cấp tại lúc nhận log; không do AI suy đoán */
    @Column(name = "NAME_CODE_AUTHOR", length = 500)
    private String nameCodeAuthor;

    /** Nguồn thông tin tác giả: UNKNOWN, PRODUCER, GIT hoặc MANUAL */
    @Column(name = "SOURCE_CODE_AUTHOR", nullable = false, length = 50)
    private String sourceCodeAuthor = "UNKNOWN";

    /** ID Dev được giao xử lý lỗi, liên kết LL_DEVELOPER.ID */
    @Column(name = "ID_ASSIGNED_DEVELOPER", precision = 11, scale = 0)
    private Long idAssignedDeveloper;

    /** Tên máy chủ gửi exception */
    @Column(name = "HOST_SOURCE", length = 255)
    private String hostSource;

    /** Phiên bản ứng dụng nguồn đang chạy */
    @Column(name = "VERSION_RELEASE", length = 100)
    private String versionRelease;

    /** Trace ID để đối chiếu request giữa các hệ thống */
    @Column(name = "CODE_TRACE", length = 255)
    private String codeTrace;

    /** Đường dẫn request đã loại bỏ thông tin nhạy cảm */
    @Column(name = "URL_REQUEST", length = 1000)
    private String urlRequest;

    /** Thời gian lỗi tại nguồn, chuyển sang UTC trước khi lưu; không có thì để NULL */
    @Column(name = "OCCURRED_DATE")
    private Instant occurredDate;

    /** Thời gian server LogLens nhận log (UTC) */
    @Column(name = "RECEIVED_DATE", nullable = false)
    private Instant receivedDate;

    /** Tên loại exception ngoài cùng trong stack trace */
    @Column(name = "TYPE_EXCEPTION", length = 500)
    private String typeException;

    /** Tên loại exception nguyên nhân gốc lấy từ chuỗi Caused by */
    @Column(name = "TYPE_ROOT_EXCEPTION", length = 500)
    private String typeRootException;

    /** Nội dung thông báo exception đã che dữ liệu nhạy cảm */
    @Lob
    @Column(name = "MESSAGE_EXCEPTION", columnDefinition = "CLOB")
    private String messageException;

    /** Tên class liên quan lấy từ stack trace */
    @Column(name = "NAME_CLASS", length = 500)
    private String nameClass;

    /** Tên hàm liên quan lấy từ stack trace */
    @Column(name = "NAME_METHOD", length = 500)
    private String nameMethod;

    /** Tên file source lấy từ stack trace */
    @Column(name = "NAME_FILE", length = 500)
    private String nameFile;

    /** Số dòng code lấy từ stack trace; không xác định thì để NULL */
    @Column(name = "LINE_NUMBER", precision = 11, scale = 0)
    private Long lineNumber;

    /** Toàn bộ stack trace đã che dữ liệu nhạy cảm, giữ đầy đủ nội dung được chấp nhận */
    @Lob
    @Column(name = "LOG_EXCEPTION", nullable = false, columnDefinition = "CLOB")
    private String logException;

    /** Thông tin bổ sung dạng JSON đã che dữ liệu nhạy cảm, backend kiểm tra định dạng */
    @Lob
    @Column(name = "INFO_CONTEXT", columnDefinition = "CLOB")
    private String infoContext;

    /** SHA-256 dạng 64 ký tự hex chữ thường của payload đã chuẩn hóa, phát hiện gửi lại khác nội dung */
    @Column(name = "KEY_HASH", nullable = false, length = 255)
    private String keyHash;

    /** Trạng thái Dev xử lý lỗi:; 1 - Chưa xử lý; 2 - Đang xử lý; 3 - Đã xử lý */
    @Column(name = "STATUS", nullable = false, precision = 4, scale = 0)
    private Integer status = 1;

    /** ID Dev đánh dấu đã xử lý, liên kết LL_DEVELOPER.ID */
    @Column(name = "RESOLVED_BY", precision = 11, scale = 0)
    private Long resolvedBy;

    /** Ngày đánh dấu đã xử lý (UTC) */
    @Column(name = "RESOLVED_DATE")
    private Instant resolvedDate;

    /** Ghi chú xử lý hiện tại của Dev */
    @Lob
    @Column(name = "NOTE_RESOLUTION", columnDefinition = "CLOB")
    private String noteResolution;

    /** Dữ liệu minh họa: 0 - Log thật; 1 - Log demo */
    @Column(name = "IS_SIMULATED", nullable = false, precision = 4, scale = 0)
    private Integer isSimulated = 0;

    /** Phiên bản bản ghi phục vụ optimistic locking */
    @Version
    @Column(name = "VERSION_NO", nullable = false, precision = 11, scale = 0)
    private Long versionNo;

    /** Phiên bản đồng bộ app: max(epoch milliseconds hiện tại, giá trị cũ + 1) */
    @Column(name = "MODIFIED_EPOCH_MS", nullable = false, precision = 19, scale = 0)
    private Long modifiedEpochMs;

    @PrePersist
    private void initializeForInsert() {
        Instant now = Instant.now();
        if (receivedDate == null) {
            receivedDate = now;
        }
        if (versionNo == null) {
            versionNo = 1L;
        }
        if (modifiedEpochMs == null) {
            modifiedEpochMs = System.currentTimeMillis();
        }
    }

    @PreUpdate
    private void advanceSyncVersion() {
        long now = System.currentTimeMillis();
        modifiedEpochMs = modifiedEpochMs == null ? now : Math.max(now, modifiedEpochMs + 1);
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getIdProject() {
        return idProject;
    }

    public void setIdProject(Long idProject) {
        this.idProject = idProject;
    }

    public String getCodeEvent() {
        return codeEvent;
    }

    public void setCodeEvent(String codeEvent) {
        this.codeEvent = codeEvent;
    }

    public String getEnvironment() {
        return environment;
    }

    public void setEnvironment(String environment) {
        this.environment = environment;
    }

    public String getNameFunction() {
        return nameFunction;
    }

    public void setNameFunction(String nameFunction) {
        this.nameFunction = nameFunction;
    }

    public Long getIdCodeAuthor() {
        return idCodeAuthor;
    }

    public void setIdCodeAuthor(Long idCodeAuthor) {
        this.idCodeAuthor = idCodeAuthor;
    }

    public String getNameCodeAuthor() {
        return nameCodeAuthor;
    }

    public void setNameCodeAuthor(String nameCodeAuthor) {
        this.nameCodeAuthor = nameCodeAuthor;
    }

    public String getSourceCodeAuthor() {
        return sourceCodeAuthor;
    }

    public void setSourceCodeAuthor(String sourceCodeAuthor) {
        this.sourceCodeAuthor = sourceCodeAuthor;
    }

    public Long getIdAssignedDeveloper() {
        return idAssignedDeveloper;
    }

    public void setIdAssignedDeveloper(Long idAssignedDeveloper) {
        this.idAssignedDeveloper = idAssignedDeveloper;
    }

    public String getHostSource() {
        return hostSource;
    }

    public void setHostSource(String hostSource) {
        this.hostSource = hostSource;
    }

    public String getVersionRelease() {
        return versionRelease;
    }

    public void setVersionRelease(String versionRelease) {
        this.versionRelease = versionRelease;
    }

    public String getCodeTrace() {
        return codeTrace;
    }

    public void setCodeTrace(String codeTrace) {
        this.codeTrace = codeTrace;
    }

    public String getUrlRequest() {
        return urlRequest;
    }

    public void setUrlRequest(String urlRequest) {
        this.urlRequest = urlRequest;
    }

    public Instant getOccurredDate() {
        return occurredDate;
    }

    public void setOccurredDate(Instant occurredDate) {
        this.occurredDate = occurredDate;
    }

    public Instant getReceivedDate() {
        return receivedDate;
    }

    public void setReceivedDate(Instant receivedDate) {
        this.receivedDate = receivedDate;
    }

    public String getTypeException() {
        return typeException;
    }

    public void setTypeException(String typeException) {
        this.typeException = typeException;
    }

    public String getTypeRootException() {
        return typeRootException;
    }

    public void setTypeRootException(String typeRootException) {
        this.typeRootException = typeRootException;
    }

    public String getMessageException() {
        return messageException;
    }

    public void setMessageException(String messageException) {
        this.messageException = messageException;
    }

    public String getNameClass() {
        return nameClass;
    }

    public void setNameClass(String nameClass) {
        this.nameClass = nameClass;
    }

    public String getNameMethod() {
        return nameMethod;
    }

    public void setNameMethod(String nameMethod) {
        this.nameMethod = nameMethod;
    }

    public String getNameFile() {
        return nameFile;
    }

    public void setNameFile(String nameFile) {
        this.nameFile = nameFile;
    }

    public Long getLineNumber() {
        return lineNumber;
    }

    public void setLineNumber(Long lineNumber) {
        this.lineNumber = lineNumber;
    }

    public String getLogException() {
        return logException;
    }

    public void setLogException(String logException) {
        this.logException = logException;
    }

    public String getInfoContext() {
        return infoContext;
    }

    public void setInfoContext(String infoContext) {
        this.infoContext = infoContext;
    }

    public String getKeyHash() {
        return keyHash;
    }

    public void setKeyHash(String keyHash) {
        this.keyHash = keyHash;
    }

    public Integer getStatus() {
        return status;
    }

    public void setStatus(Integer status) {
        this.status = status;
    }

    public Long getResolvedBy() {
        return resolvedBy;
    }

    public void setResolvedBy(Long resolvedBy) {
        this.resolvedBy = resolvedBy;
    }

    public Instant getResolvedDate() {
        return resolvedDate;
    }

    public void setResolvedDate(Instant resolvedDate) {
        this.resolvedDate = resolvedDate;
    }

    public String getNoteResolution() {
        return noteResolution;
    }

    public void setNoteResolution(String noteResolution) {
        this.noteResolution = noteResolution;
    }

    public Integer getIsSimulated() {
        return isSimulated;
    }

    public void setIsSimulated(Integer isSimulated) {
        this.isSimulated = isSimulated;
    }

    public Long getVersionNo() {
        return versionNo;
    }

    public void setVersionNo(Long versionNo) {
        this.versionNo = versionNo;
    }

    public Long getModifiedEpochMs() {
        return modifiedEpochMs;
    }

    public void setModifiedEpochMs(Long modifiedEpochMs) {
        this.modifiedEpochMs = modifiedEpochMs;
    }
}
