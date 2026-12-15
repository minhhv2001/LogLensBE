package com.loglens.helper;

import com.loglens.config.exception.IngestException;
import lombok.extern.log4j.Log4j2;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.mail.MailPreparationException;
import org.springframework.stereotype.Service;
import org.springframework.util.StreamUtils;
import org.springframework.web.util.HtmlUtils;

import javax.mail.internet.MimeMessage;
import javax.mail.MessagingException;
import java.io.InputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Year;

@Service
@Log4j2
public class AuthEmailSender {
    private final ObjectProvider<JavaMailSender> sender;
    private final String from;

    private final String host;

    public AuthEmailSender(ObjectProvider<JavaMailSender> sender,
            @Value("${loglens.mail.from:${SMTP_FROM:}}") String from,
            @Value("${spring.mail.host:${SMTP_HOST:}}") String host) {
        this.sender = sender;
        this.from = from;
        this.host = host;
    }

    public void configured() {
        if (host.trim().isEmpty() || from.trim().isEmpty() || sender.getIfAvailable() == null)
            throw new IngestException(HttpStatus.SERVICE_UNAVAILABLE, "MAIL_NOT_CONFIGURED",
                    "Server chưa cấu hình SMTP gửi mã xác thực email");
    }

    public void send(String email, String purpose, String code) {
        configured();
        Copy copy = copy(purpose);
        long started = System.nanoTime();
        log.info("EMAIL_SEND_START purpose={}", purpose);
        try {
            JavaMailSender transport = sender.getObject();
            MimeMessage message = transport.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, MimeMessageHelper.MULTIPART_MODE_MIXED_RELATED,
                    StandardCharsets.UTF_8.name());
            helper.setFrom(from, "LogLens");
            helper.setTo(email);
            helper.setSubject("LogLens · " + copy.title);
            // Plain and HTML alternatives are both real OTP messages; the logo lives inside the MIME email.
            helper.setText(plain(copy, code), html(copy, code));
            helper.addInline("loglens-logo", new ClassPathResource("mail/loglens-logo.png"), "image/png");
            transport.send(message);
            log.info("EMAIL_SMTP_ACCEPTED purpose={} durationMs={}", purpose, (System.nanoTime() - started) / 1000000);
        } catch (MessagingException | IOException failure) {
            log.error("EMAIL_PREPARATION_FAILED purpose={} type={} durationMs={}", purpose,
                    failure.getClass().getSimpleName(), (System.nanoTime() - started) / 1000000);
            throw new MailPreparationException("Không tạo được email xác thực LogLens", failure);
        } catch (RuntimeException failure) {
            // Never print the MIME body or OTP into application logs.
            log.error("EMAIL_SEND_FAILED purpose={} type={} durationMs={}", purpose, failure.getClass().getSimpleName(),
                    (System.nanoTime() - started) / 1000000);
            throw failure;
        }
    }

    private String html(Copy copy, String code) throws IOException {
        String template;
        try (InputStream input = new ClassPathResource("mail/auth-code.html").getInputStream()) {
            template = StreamUtils.copyToString(input, StandardCharsets.UTF_8);
        }
        return template.replace("{{title}}", HtmlUtils.htmlEscape(copy.title))
                .replace("{{lead}}", HtmlUtils.htmlEscape(copy.lead))
                .replace("{{instruction}}", HtmlUtils.htmlEscape(copy.instruction))
                .replace("{{securityNote}}", HtmlUtils.htmlEscape(copy.security))
                .replace("{{code}}", HtmlUtils.htmlEscape(code))
                .replace("{{year}}", String.valueOf(Year.now().getValue()));
    }

    private String plain(Copy copy, String code) {
        return "LogLens | " + copy.title + "\n\nXin chào,\n\n" + copy.lead + "\n" + copy.instruction +
                "\n\nMã xác thực: " + code
                + "\nHiệu lực 10 phút, chỉ sử dụng một lần.\n\nKhông chia sẻ mã xác thực với bất kỳ ai.\n" +
                copy.security
                + "\n\nLogLens · An tâm vận hành\nEmail tự động, vui lòng không trả lời.";
    }

    private static Copy copy(String purpose) {
        if ("RESET_PASSWORD".equals(purpose)) return new Copy("Đặt lại mật khẩu",
                "Chúng tôi nhận được yêu cầu đặt lại mật khẩu cho tài khoản LogLens của bạn.",
                "Nhập mã dưới đây tại màn Quên mật khẩu trong ứng dụng để tạo mật khẩu mới.",
                "Nếu bạn không gửi yêu cầu này, hãy bỏ qua email. Mật khẩu của bạn chỉ thay đổi sau khi xác thực và hoàn tất thao tác.");
        if ("CHANGE_PASSWORD".equals(purpose))
            return new Copy("Xác nhận đổi mật khẩu", "Bạn đang thực hiện thay đổi mật khẩu cho tài khoản LogLens.",
                    "Quay lại màn Đổi mật khẩu trong ứng dụng và nhập mã dưới đây để xác nhận.",
                    "Nếu bạn không thực hiện yêu cầu này, hãy bỏ qua email. Yêu cầu gửi mã chưa làm thay đổi mật khẩu hiện tại.");
        return new Copy("Xác thực địa chỉ email",
                "Xác nhận địa chỉ email để hoàn tất xác thực tài khoản LogLens của bạn.",
                "Nhập mã dưới đây tại màn Xác thực email trong ứng dụng để tiếp tục.",
                "Nếu bạn không yêu cầu xác thực tài khoản LogLens, bạn có thể bỏ qua email này.");
    }

    private static final class Copy {
        final String title, lead, instruction, security;

        Copy(String title, String lead, String instruction, String security) {
            this.title = title;
            this.lead = lead;
            this.instruction = instruction;
            this.security = security;
        }
    }
}
