package com.loglens.service;

import lombok.extern.log4j.Log4j2;


import com.loglens.exception.IngestException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
@Log4j2
public class AuthEmailSender {
    private final ObjectProvider<JavaMailSender> sender;
    private final String from, host;

    public AuthEmailSender(ObjectProvider<JavaMailSender> sender, @Value("${loglens.mail.from:${SMTP_FROM:}}") String from, @Value("${spring.mail.host:${SMTP_HOST:}}") String host) {
        this.sender = sender;
        this.from = from;
        this.host = host;
    }

    public void configured() {
        if (host.trim().isEmpty() || from.trim().isEmpty() || sender.getIfAvailable() == null)
            throw new IngestException(HttpStatus.SERVICE_UNAVAILABLE, "MAIL_NOT_CONFIGURED", "Server chưa cấu hình SMTP gửi mã xác thực email");
    }

    public void send(String email, String purpose, String code) {
        configured();
        String action = "RESET_PASSWORD".equals(purpose) ? "đặt lại mật khẩu" : "CHANGE_PASSWORD".equals(purpose) ? "đổi mật khẩu" : "xác thực email";
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(email);
        message.setSubject("LogLens - Mã " + action);
        message.setText("Mã " + action + " của bạn: " + code + "\n\nMã có hiệu lực 10 phút và chỉ dùng một lần. Không chia sẻ mã này. Nếu bạn không yêu cầu, hãy bỏ qua email.");
        long started = System.nanoTime();
        log.info("EMAIL_SEND_START purpose={}", purpose);
        try {
            sender.getObject().send(message);
            log.info("EMAIL_SMTP_ACCEPTED purpose={} durationMs={}", purpose, (System.nanoTime() - started) / 1000000);
        } catch (RuntimeException failure) {
            log.error("EMAIL_SEND_FAILED purpose={} durationMs={}", purpose, (System.nanoTime() - started) / 1000000, failure);
            throw failure;
        }
    }
}
