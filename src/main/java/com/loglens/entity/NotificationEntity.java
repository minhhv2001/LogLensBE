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
@Table(name = "LL_NOTIFICATION", uniqueConstraints = {
        @UniqueConstraint(name = "LL_NOTI_DEDUPE_UQ", columnNames = {"ID_DEVELOPER", "KEY_DEDUPE"})
})
@SequenceGenerator(name = "LL_NOTIFICATION_GEN", sequenceName = "LL_NOTIFICATION_SEQ", allocationSize = 1)
public class NotificationEntity extends BaseEntity {

    /** ID tự tăng bằng sequence */
    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "LL_NOTIFICATION_GEN")
    @Column(name = "ID", nullable = false, precision = 11, scale = 0)
    private Long id;

    /** ID lỗi mở khi Dev bấm thông báo, liên kết LL_ERROR_LOG.ID */
    @Column(name = "ID_LOG", nullable = false, precision = 11, scale = 0)
    private Long idLog;

    /** ID Dev nhận thông báo, liên kết LL_DEVELOPER.ID */
    @Column(name = "ID_DEVELOPER", nullable = false, precision = 11, scale = 0)
    private Long idDeveloper;

    /** Khóa chống tạo lại cùng một thông báo cho cùng Dev */
    @Column(name = "KEY_DEDUPE", nullable = false, length = 255)
    private String keyDedupe;

    /** Tiêu đề thông báo */
    @Column(name = "TITLE", nullable = false, length = 500)
    private String title;

    /** Nội dung thông báo đã loại bỏ dữ liệu nhạy cảm */
    @Lob
    @Column(name = "CONTENT", nullable = false, columnDefinition = "CLOB")
    private String content;

    /** Ngày Dev đọc thông báo (UTC); NULL là chưa đọc */
    @Column(name = "READ_DATE")
    private Instant readDate;

    /** Trạng thái gửi:; PENDING - Chờ gửi; SENT - Provider đã nhận; FAILED - Gửi lỗi; SKIPPED - Bỏ qua do thiết bị hoặc tài khoản không hợp lệ */
    @Column(name = "STATUS_PUSH", nullable = false, length = 50)
    private String statusPush = "PENDING";

    /** Số lần đã thử gửi push */
    @Column(name = "COUNT_PUSH", nullable = false, precision = 4, scale = 0)
    private Integer countPush = 0;

    /** Thời gian thử gửi push tiếp theo (UTC) */
    @Column(name = "NEXT_PUSH_DATE", nullable = false)
    private Instant nextPushDate;

    /** Ngày provider chấp nhận push (UTC), chưa có nghĩa Dev đã đọc */
    @Column(name = "PUSH_DATE")
    private Instant pushDate;

    /** Thông tin lỗi gửi push gần nhất */
    @Lob
    @Column(name = "ERROR_PUSH", columnDefinition = "CLOB")
    private String errorPush;

    @PrePersist
    private void initializeForInsert() {
        Instant now = Instant.now();
        if (nextPushDate == null) {
            nextPushDate = now;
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

    public Long getIdDeveloper() {
        return idDeveloper;
    }

    public void setIdDeveloper(Long idDeveloper) {
        this.idDeveloper = idDeveloper;
    }

    public String getKeyDedupe() {
        return keyDedupe;
    }

    public void setKeyDedupe(String keyDedupe) {
        this.keyDedupe = keyDedupe;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public Instant getReadDate() {
        return readDate;
    }

    public void setReadDate(Instant readDate) {
        this.readDate = readDate;
    }

    public String getStatusPush() {
        return statusPush;
    }

    public void setStatusPush(String statusPush) {
        this.statusPush = statusPush;
    }

    public Integer getCountPush() {
        return countPush;
    }

    public void setCountPush(Integer countPush) {
        this.countPush = countPush;
    }

    public Instant getNextPushDate() {
        return nextPushDate;
    }

    public void setNextPushDate(Instant nextPushDate) {
        this.nextPushDate = nextPushDate;
    }

    public Instant getPushDate() {
        return pushDate;
    }

    public void setPushDate(Instant pushDate) {
        this.pushDate = pushDate;
    }

    public String getErrorPush() {
        return errorPush;
    }

    public void setErrorPush(String errorPush) {
        this.errorPush = errorPush;
    }
}
