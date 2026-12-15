package com.loglens.controller;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.loglens.config.authentication.DeveloperAuthorizer;
import com.loglens.helper.DeviceIdentity;
import com.loglens.oracle.entity.LlDeveloper;
import com.loglens.service.auth.DeveloperAuthService;
import lombok.extern.log4j.Log4j2;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;
import javax.validation.constraints.Email;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Pattern;
import javax.validation.constraints.Size;
import javax.validation.Valid;

@RestController
@RequestMapping({"", "/v1"})
@Log4j2
public class AuthController {
    private final DeveloperAuthorizer auth;
    private final DeveloperAuthService service;
    private final ObjectMapper mapper;

    public AuthController(DeveloperAuthorizer auth, DeveloperAuthService service, ObjectMapper mapper) {
        this.auth = auth;
        this.service = service;
        this.mapper = mapper;
    }

    public static class Login {
        @NotBlank
        @Size(max = 100)
        public String username;
        @NotBlank
        @Size(max = 256)
        public String password;
    }

    public static class Code {
        @NotBlank
        @Pattern(regexp = "[0-9]{6}")
        public String code;
    }

    public static class ChangePassword extends Code {
        @NotBlank
        @Size(max = 256)
        public String currentPassword;
        @NotBlank
        @Size(max = 72)
        public String newPassword;
    }

    public static class EmailRequest {
        @NotBlank
        @Email
        @Size(max = 255)
        public String email;
    }

    public static class ResetPassword extends EmailRequest {
        @NotBlank
        @Pattern(regexp = "[0-9]{6}")
        public String code;
        @NotBlank
        @Size(max = 72)
        public String newPassword;
    }

    public static class CreateDeveloper {
        @NotBlank
        @Pattern(regexp = "[A-Za-z0-9._-]{3,100}")
        public String username;
        @NotBlank
        @Size(max = 500)
        public String name;
        @NotBlank
        @Size(max = 100)
        public String code;
        @NotBlank
        @Email
        @Size(max = 255)
        public String email;
    }

    @PostMapping("/auth/login")
    public ObjectNode login(@Valid @RequestBody Login body, HttpServletRequest request) {
        log.info("API_LOGIN");
        ObjectNode result = service.login(body.username, body.password, request.getRemoteAddr(),
                DeviceIdentity.from(request));
        log.info("LOGIN_SUCCEEDED");
        return result;
    }

    @GetMapping("/auth/me")
    public ObjectNode me(HttpServletRequest request) {
        log.info("API_AUTH_ME");
        return auth.profile(auth.require(request));
    }

    @PostMapping("/auth/password/send-code")
    public ObjectNode passwordCode(HttpServletRequest request) {
        log.info("API_SEND_PASSWORD_OTP");
        service.sendCode(auth.session(request), "CHANGE_PASSWORD");
        return message("Đã gửi mã OTP đổi mật khẩu đến email đã đăng ký");
    }

    @PostMapping("/auth/password/change")
    public ObjectNode change(@Valid @RequestBody ChangePassword body, HttpServletRequest request) {
        log.info("API_CHANGE_PASSWORD");
        ObjectNode result = service.changePassword(auth.session(request), body.currentPassword, body.newPassword,
                body.code);
        log.info("PASSWORD_CHANGE_COMMITTED");
        return result;
    }

    @PostMapping("/auth/email/send-code")
    public ObjectNode emailCode(HttpServletRequest request) {
        log.info("API_SEND_EMAIL_OTP");
        service.sendCode(auth.session(request), "VERIFY_EMAIL");
        return message("Đã gửi mã xác thực đến email đã đăng ký");
    }

    @PostMapping("/auth/email/verify")
    public ObjectNode verify(@Valid @RequestBody Code body, HttpServletRequest request) {
        log.info("API_VERIFY_EMAIL");
        ObjectNode result = service.verifyEmail(auth.session(request), body.code);
        log.info("EMAIL_VERIFICATION_COMMITTED");
        return result;
    }

    @PostMapping("/auth/password/forgot")
    public ResponseEntity<ObjectNode> forgot(@Valid @RequestBody EmailRequest body, HttpServletRequest request) {
        log.info("API_FORGOT_PASSWORD");
        service.forgot(body.email, request.getRemoteAddr());
        return ResponseEntity.accepted().body(message(
                "Nếu email thuộc tài khoản đang hoạt động, bạn sẽ nhận mã đặt lại mật khẩu. Kiểm tra cả thư rác."));
    }

    @PostMapping("/auth/password/reset")
    public ObjectNode reset(@Valid @RequestBody ResetPassword body, HttpServletRequest request) {
        log.info("API_RESET_PASSWORD");
        service.resetPassword(body.email, body.newPassword, body.code, request.getRemoteAddr());
        log.info("PASSWORD_RESET_COMMITTED");
        return message("Đã đặt lại mật khẩu. Vui lòng đăng nhập bằng mật khẩu mới.");
    }

    @PostMapping("/auth/logout")
    public ObjectNode logout(HttpServletRequest request) {
        log.info("API_LOGOUT");
        service.logout(auth.session(request));
        log.info("LOGOUT_COMMITTED");
        return message("Đã đăng xuất và thu hồi các phiên đăng nhập cũ");
    }

    @PostMapping("/developers")
    public ResponseEntity<ObjectNode> create(@Valid @RequestBody CreateDeveloper body, HttpServletRequest request) {
        log.info("API_CREATE_DEVELOPER");
        LlDeveloper created = service.create(auth.session(request), body.username, body.name,
                body.code, body.email);
        log.info("DEVELOPER_CREATED targetDeveloperId={}", created.getId());
        return ResponseEntity.status(HttpStatus.CREATED).body(auth.profile(created));
    }

    private ObjectNode message(String message) {
        return mapper.createObjectNode().put("message", message);
    }
}
