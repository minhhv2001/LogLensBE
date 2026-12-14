package com.loglens.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.time.Instant;
import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.SequenceGenerator;
import javax.persistence.Table;
import javax.persistence.UniqueConstraint;

@Entity
@Table(name = "LL_DEVELOPER", uniqueConstraints = {
        @UniqueConstraint(name = "LL_DEV_CODE_UQ", columnNames = {"CODE_DEVELOPER"}),
        @UniqueConstraint(name = "LL_DEV_USERNAME_UQ", columnNames = {"USERNAME"}),
        @UniqueConstraint(name = "LL_DEV_DEVICE_UQ", columnNames = {"DEVICE_ID"}),
        @UniqueConstraint(name = "LL_DEV_FCM_HASH_UQ", columnNames = {"FCM_TOKEN_HASH"})
})
@SequenceGenerator(name = "LL_DEVELOPER_GEN", sequenceName = "LL_DEVELOPER_SEQ", allocationSize = 1)
public class DeveloperEntity extends BaseEntity {

    /** ID tự tăng bằng sequence */
    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "LL_DEVELOPER_GEN")
    @Column(name = "ID", nullable = false, precision = 11, scale = 0)
    private Long id;

    /** Mã Dev dùng để đối chiếu tác giả do hệ thống nguồn gửi về */
    @Column(name = "CODE_DEVELOPER", nullable = false, length = 100)
    private String codeDeveloper;

    /** Tên đăng nhập, lưu chữ thường */
    @Column(name = "USERNAME", nullable = false, length = 100)
    private String username;

    /** Mật khẩu đã băm bằng PasswordEncoder, không lưu mật khẩu rõ */
    @JsonIgnore
    @Column(name = "PASSWORD_HASH", nullable = false, length = 255)
    private String passwordHash;

    /** Họ tên Dev */
    @Column(name = "NAME_DEVELOPER", nullable = false, length = 500)
    private String nameDeveloper;

    /** Email của Dev */
    @Column(name = "EMAIL", length = 255)
    private String email;

    /** Quyền tài khoản: ADMIN - Quản trị; DEV - Lập trình viên */
    @Column(name = "USER_ROLE", nullable = false, length = 50)
    private String userRole = "DEV";

    /** Trạng thái tài khoản: 0 - Khóa; 1 - Hoạt động */
    @Column(name = "STATUS", nullable = false, precision = 4, scale = 0)
    private Integer status = 1;

    /** Mã installation của một thiết bị Android nhận push hiện tại */
    @Column(name = "DEVICE_ID", length = 255)
    private String deviceId;

    /** Token FCM của thiết bị hiện tại */
    @JsonIgnore
    @Column(name = "FCM_TOKEN", length = 2000)
    private String fcmToken;

    /** SHA-256 dạng 64 ký tự hex chữ thường của token FCM, chống gắn trùng token */
    @JsonIgnore
    @Column(name = "FCM_TOKEN_HASH", length = 255)
    private String fcmTokenHash;

    /** Ngày cập nhật thiết bị và token FCM (UTC) */
    @Column(name = "DEVICE_DATE")
    private Instant deviceDate;

    /** Ngày đăng nhập gần nhất (UTC) */
    @Column(name = "LOGIN_DATE")
    private Instant loginDate;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getCodeDeveloper() {
        return codeDeveloper;
    }

    public void setCodeDeveloper(String codeDeveloper) {
        this.codeDeveloper = codeDeveloper;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public String getNameDeveloper() {
        return nameDeveloper;
    }

    public void setNameDeveloper(String nameDeveloper) {
        this.nameDeveloper = nameDeveloper;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getUserRole() {
        return userRole;
    }

    public void setUserRole(String userRole) {
        this.userRole = userRole;
    }

    public Integer getStatus() {
        return status;
    }

    public void setStatus(Integer status) {
        this.status = status;
    }

    public String getDeviceId() {
        return deviceId;
    }

    public void setDeviceId(String deviceId) {
        this.deviceId = deviceId;
    }

    public String getFcmToken() {
        return fcmToken;
    }

    public void setFcmToken(String fcmToken) {
        this.fcmToken = fcmToken;
    }

    public String getFcmTokenHash() {
        return fcmTokenHash;
    }

    public void setFcmTokenHash(String fcmTokenHash) {
        this.fcmTokenHash = fcmTokenHash;
    }

    public Instant getDeviceDate() {
        return deviceDate;
    }

    public void setDeviceDate(Instant deviceDate) {
        this.deviceDate = deviceDate;
    }

    public Instant getLoginDate() {
        return loginDate;
    }

    public void setLoginDate(Instant loginDate) {
        this.loginDate = loginDate;
    }
}
