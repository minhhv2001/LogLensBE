package com.loglens.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.loglens.service.*;
import javax.servlet.http.HttpServletRequest;
import javax.validation.Valid;
import javax.validation.constraints.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@org.springframework.web.bind.annotation.RequestMapping({"", "/v1"})
public class AuthController {
    private final DeveloperAuthorizer auth;private final DeveloperAuthService service;private final ObjectMapper mapper;
    public AuthController(DeveloperAuthorizer auth,DeveloperAuthService service,ObjectMapper mapper){this.auth=auth;this.service=service;this.mapper=mapper;}
    public static class Login { @NotBlank @Size(max=100) public String username; @NotBlank @Size(max=256) public String password; }
    public static class Code { @NotBlank @Pattern(regexp="[0-9]{6}") public String code; }
    public static class ChangePassword extends Code { @NotBlank @Size(max=256) public String currentPassword; @NotBlank @Size(max=72) public String newPassword; }
    public static class Email { @NotBlank @javax.validation.constraints.Email @Size(max=255) public String email; }
    public static class ResetPassword extends Email { @NotBlank @Pattern(regexp="[0-9]{6}") public String code; @NotBlank @Size(max=72) public String newPassword; }
    public static class CreateDeveloper {
        @NotBlank @Pattern(regexp="[A-Za-z0-9._-]{3,100}") public String username;
        @NotBlank @Size(max=500) public String name;
        @NotBlank @Size(max=100) public String code;
        @NotBlank @javax.validation.constraints.Email @Size(max=255) public String email;
    }
    @PostMapping("/auth/login")
    public ObjectNode login(@Valid @RequestBody Login body,HttpServletRequest request){return service.login(body.username,body.password,request.getRemoteAddr(),DeviceIdentity.from(request));}
    @GetMapping("/auth/me")
    public ObjectNode me(HttpServletRequest request){return auth.profile(auth.require(request));}
    @PostMapping("/auth/password/send-code")
    public ObjectNode passwordCode(HttpServletRequest request){service.sendCode(auth.session(request),"CHANGE_PASSWORD");return message("Đã gửi mã OTP đổi mật khẩu đến email đã đăng ký");}
    @PostMapping("/auth/password/change")
    public ObjectNode change(@Valid @RequestBody ChangePassword body,HttpServletRequest request){return service.changePassword(auth.session(request),body.currentPassword,body.newPassword,body.code);}
    @PostMapping("/auth/email/send-code")
    public ObjectNode emailCode(HttpServletRequest request){service.sendCode(auth.session(request),"VERIFY_EMAIL");return message("Đã gửi mã xác thực đến email đã đăng ký");}
    @PostMapping("/auth/email/verify")
    public ObjectNode verify(@Valid @RequestBody Code body,HttpServletRequest request){return service.verifyEmail(auth.session(request),body.code);}
    @PostMapping("/auth/password/forgot")
    public ResponseEntity<ObjectNode> forgot(@Valid @RequestBody Email body,HttpServletRequest request){
        service.forgot(body.email,request.getRemoteAddr());return ResponseEntity.accepted().body(message("Nếu email thuộc tài khoản đang hoạt động, bạn sẽ nhận mã đặt lại mật khẩu. Kiểm tra cả thư rác."));
    }
    @PostMapping("/auth/password/reset")
    public ObjectNode reset(@Valid @RequestBody ResetPassword body,HttpServletRequest request){service.resetPassword(body.email,body.newPassword,body.code,request.getRemoteAddr());return message("Đã đặt lại mật khẩu. Vui lòng đăng nhập bằng mật khẩu mới.");}
    @PostMapping("/auth/logout")
    public ObjectNode logout(HttpServletRequest request){service.logout(auth.session(request));return message("Đã đăng xuất và thu hồi các phiên đăng nhập cũ");}
    @PostMapping("/developers")
    public ResponseEntity<ObjectNode> create(@Valid @RequestBody CreateDeveloper body,HttpServletRequest request){return ResponseEntity.status(HttpStatus.CREATED).body(auth.profile(service.create(auth.session(request),body.username,body.name,body.code,body.email)));}
    private ObjectNode message(String message){return mapper.createObjectNode().put("message",message);}
}
