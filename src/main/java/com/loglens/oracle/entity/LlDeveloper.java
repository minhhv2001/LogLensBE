package com.loglens.oracle.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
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
import javax.persistence.SequenceGenerator;
import javax.persistence.Table;
import javax.persistence.UniqueConstraint;
import java.time.Instant;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "LL_DEVELOPER", uniqueConstraints = {
        @UniqueConstraint(name = "LL_DEV_CODE_UQ", columnNames = {"CODE_DEVELOPER"}),
        @UniqueConstraint(name = "LL_DEV_USERNAME_UQ", columnNames = {"USERNAME"}),
        @UniqueConstraint(name = "LL_DEV_DEVICE_UQ", columnNames = {"DEVICE_ID"}),
        @UniqueConstraint(name = "LL_DEV_FCM_HASH_UQ", columnNames = {"FCM_TOKEN_HASH"})
})
public class LlDeveloper extends BaseEntity {

    /**
     * ID tự tăng bằng sequence
     */
    @Id
    @SequenceGenerator(name = "LL_DEVELOPER_SEQ", sequenceName = "LL_DEVELOPER_SEQ", allocationSize = 1)
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "LL_DEVELOPER_SEQ")
    @Column(name = "ID", nullable = false, precision = 11, scale = 0)
    private Long id;

    /**
     * Mã Dev dùng để đối chiếu tác giả do hệ thống nguồn gửi về
     */
    @Column(name = "CODE_DEVELOPER", nullable = false, length = 100)
    private String codeDeveloper;

    /**
     * Tên đăng nhập, lưu chữ thường
     */
    @Column(name = "USERNAME", nullable = false, length = 100)
    private String username;

    /**
     * Mật khẩu đã băm bằng PasswordEncoder, không lưu mật khẩu rõ
     */
    @JsonIgnore
    @Column(name = "PASSWORD_HASH", nullable = false, length = 255)
    private String passwordHash;

    /**
     * Họ tên Dev
     */
    @Column(name = "NAME_DEVELOPER", nullable = false, length = 500)
    private String nameDeveloper;

    /**
     * Email của Dev
     */
    @Column(name = "EMAIL", length = 255)
    private String email;

    /**
     * Các email dùng để commit Git, phân cách bằng dấu chấm phẩy
     */
    @Column(name = "GIT_EMAILS", length = 1000)
    private String gitEmails;

    /**
     * Số điện thoại Dev
     */
    @Column(name = "PHONE_NUMBER", length = 20)
    private String phoneNumber;

    /**
     * Ảnh JPEG data URL; chỉ trả qua DTO hồ sơ, không serialize entity
     */
    @JsonIgnore
    @Lob
    @Column(name = "AVATAR_IMAGE")
    private String avatarImage;

    /**
     * Quyền tài khoản: ADMIN - Quản trị; DEV - Lập trình viên
     */
    @Column(name = "USER_ROLE", nullable = false, length = 50)
    private String userRole = "DEV";

    /**
     * Trạng thái tài khoản: 0 - Khóa; 1 - Hoạt động
     */
    @Column(name = "STATUS", nullable = false, precision = 4, scale = 0)
    private Integer status = 1;

    /**
     * Mã installation của một thiết bị Android nhận push hiện tại
     */
    @Column(name = "DEVICE_ID", length = 255)
    private String deviceId;

    /**
     * Token FCM của thiết bị hiện tại
     */
    @JsonIgnore
    @Column(name = "FCM_TOKEN", length = 2000)
    private String fcmToken;

    /**
     * SHA-256 dạng 64 ký tự hex chữ thường của token FCM, chống gắn trùng token
     */
    @JsonIgnore
    @Column(name = "FCM_TOKEN_HASH", length = 255)
    private String fcmTokenHash;

    /**
     * Ngày cập nhật thiết bị và token FCM (UTC)
     */
    @Column(name = "DEVICE_DATE")
    private Instant deviceDate;

    /**
     * Ngày đăng nhập gần nhất (UTC)
     */
    @Column(name = "LOGIN_DATE")
    private Instant loginDate;

    @Column(name = "PASSWORD_CHANGED_DATE")
    private Instant passwordChangedDate;
    /**
     * Tăng để thu hồi toàn bộ token cũ khi đổi mật khẩu/đăng xuất
     */
    @Column(name = "AUTH_VERSION", nullable = false, precision = 11, scale = 0)
    private Long authVersion = 0L;
    @Column(name = "EMAIL_VERIFIED_DATE")
    private Instant emailVerifiedDate;
    @JsonIgnore
    @Column(name = "OTP_HASH", length = 255)
    private String otpHash;
    @JsonIgnore
    @Column(name = "OTP_PURPOSE", length = 50)
    private String otpPurpose;
    @JsonIgnore
    @Column(name = "OTP_EXPIRED_DATE")
    private Instant otpExpiredDate;
    @JsonIgnore
    @Column(name = "OTP_ATTEMPTS", nullable = false, precision = 4, scale = 0)
    private Integer otpAttempts = 0;
    @JsonIgnore
    @Column(name = "OTP_SENT_DATE")
    private Instant otpSentDate;
}
