package com.loglens.service.auth.impl;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.loglens.config.authentication.AuthRateLimiter;
import com.loglens.config.authentication.DeveloperAuthorizer;
import com.loglens.config.exception.IngestException;
import com.loglens.helper.AuthEmailSender;
import com.loglens.oracle.entity.LlDeveloper;
import com.loglens.oracle.repository.LlDeveloperRepository;
import com.loglens.service.auth.DeveloperAuthService;
import lombok.extern.log4j.Log4j2;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

@Service("developerAuthService")
@Log4j2
public class DeveloperAuthServiceImpl implements DeveloperAuthService {
    private final LlDeveloperRepository developers;
    private final DeveloperAuthorizer auth;
    private final AuthEmailSender email;
    private final AuthRateLimiter rates;
    private final TransactionTemplate tx;
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder(12);
    private final String dummyHash = passwords.encode("not-an-account-password");
    private final SecureRandom random = new SecureRandom();

    public DeveloperAuthServiceImpl(LlDeveloperRepository developers, DeveloperAuthorizer auth, AuthEmailSender email,
            AuthRateLimiter rates, PlatformTransactionManager manager) {
        this.developers = developers;
        this.auth = auth;
        this.email = email;
        this.rates = rates;
        this.tx = new TransactionTemplate(manager);
    }

    @Override
    @Transactional
    public ObjectNode login(String username, String password, String remote, String device) {
        log.info("AUTH_LOGIN_START");
        auth.configured();
        String name = username.trim().toLowerCase(Locale.ROOT);
        rates.check("login-ip:" + remote, 30, 900);
        rates.check("login-user:" + name, 10, 900);
        LlDeveloper found = developers.findByUsername(name).orElse(null);
        LlDeveloper developer = found == null ? null : developers.lockById(found.getId()).orElse(null);
        boolean matches = matches(password, developer == null ? dummyHash : developer.getPasswordHash());
        if (developer == null || !matches || !Integer.valueOf(1).equals(developer.getStatus()))
            throw new IngestException(HttpStatus.UNAUTHORIZED, "LOGIN_FAILED",
                    "Tên đăng nhập hoặc mật khẩu không đúng");
        developer.setLoginDate(Instant.now());
        developers.save(developer);
        return auth.issue(developer, device);
    }

    @Override
    public void sendCode(DeveloperAuthorizer.Session session, String purpose) {
        log.info("AUTH_SEND_OTP developerId={} purpose={}", session.developer.getId(), purpose);
        auth.configured();
        email.configured();
        rates.check("otp-send:" + session.developer.getId(), 60, 3600);
        final String code = String.format(Locale.ROOT, "%06d", random.nextInt(1000000));
        String address = tx.execute(status -> {
            LlDeveloper d = fresh(session);
            prepare(d, purpose, code);
            return d.getEmail();
        });
        try {
            email.send(address, purpose, code);
        } catch (RuntimeException failed) {
            throw new IngestException(HttpStatus.SERVICE_UNAVAILABLE, "EMAIL_SEND_FAILED",
                    "Chưa gửi được mã email. Vui lòng thử lại sau.");
        }
    }

    @Override
    public void forgot(String address, String remote) {
        log.info("AUTH_FORGOT_PASSWORD_START");
        auth.configured();
        email.configured();
        String normalized = address.trim().toLowerCase(Locale.ROOT);
        rates.check("forgot-ip:" + remote, 120, 3600);
        rates.check("forgot-email:" + normalized, 60, 3600);
        final String code = String.format(Locale.ROOT, "%06d", random.nextInt(1000000));
        String target = tx.execute(status -> {
            List<LlDeveloper> found = developers.findByEmailIgnoreCaseAndStatus(normalized, 1);
            if (found.size() != 1) return null;
            LlDeveloper d = developers.lockById(found.get(0).getId()).orElse(null);
            if (d == null || !Integer.valueOf(1).equals(d.getStatus()) || !normalized.equalsIgnoreCase(d.getEmail()))
                return null;
            if (d.getOtpSentDate() != null && d.getOtpSentDate().plusSeconds(60).isAfter(Instant.now())) return null;
            prepare(d, "RESET_PASSWORD", code);
            return d.getEmail();
        });
        if (target != null) try {
            email.send(target, "RESET_PASSWORD", code);
        } catch (RuntimeException failed) {
            log.warn("Password reset email could not be delivered; check SMTP configuration");
        }
    }

    @Override
    @Transactional(noRollbackFor = IngestException.class)
    public ObjectNode changePassword(DeveloperAuthorizer.Session session, String current, String next, String code) {
        log.info("AUTH_CHANGE_PASSWORD developerId={}", session.developer.getId());
        validatePassword(next);
        rates.check("password-change:" + session.developer.getId(), 10, 900);
        LlDeveloper d = fresh(session);
        if (!matches(current, d.getPasswordHash())) throw IngestException.invalid("Mật khẩu hiện tại không đúng");
        verifyOtp(d, "CHANGE_PASSWORD", code);
        if (matches(next, d.getPasswordHash()))
            throw IngestException.invalid("Mật khẩu mới phải khác mật khẩu hiện tại");
        replacePassword(d, next);
        return auth.issue(d, session.deviceId, session.expiresAt);
    }

    @Override
    @Transactional(noRollbackFor = IngestException.class)
    public void resetPassword(String address, String next, String code, String remote) {
        log.info("AUTH_RESET_PASSWORD_START");
        auth.configured();
        validatePassword(next);
        String normalized = address.trim().toLowerCase(Locale.ROOT);
        rates.check("reset-ip:" + remote, 20, 900);
        rates.check("reset-email:" + normalized, 10, 900);
        List<LlDeveloper> found = developers.findByEmailIgnoreCaseAndStatus(normalized, 1);
        if (found.size() != 1) throw invalidOtp();
        LlDeveloper d = developers.lockById(found.get(0).getId()).orElseThrow(DeveloperAuthServiceImpl::invalidOtp);
        if (!Integer.valueOf(1).equals(d.getStatus()) || !normalized.equalsIgnoreCase(d.getEmail())) throw invalidOtp();
        verifyOtp(d, "RESET_PASSWORD", code);
        if (matches(next, d.getPasswordHash()))
            throw IngestException.invalid("Mật khẩu mới phải khác mật khẩu hiện tại");
        replacePassword(d, next);
    }

    @Override
    @Transactional(noRollbackFor = IngestException.class)
    public ObjectNode verifyEmail(DeveloperAuthorizer.Session session, String code) {
        log.info("AUTH_VERIFY_EMAIL developerId={}", session.developer.getId());
        LlDeveloper d = fresh(session);
        verifyOtp(d, "VERIFY_EMAIL", code);
        d.setEmailVerifiedDate(Instant.now());
        clearOtp(d);
        revoke(d);
        developers.save(d);
        return auth.issue(d, session.deviceId, session.expiresAt);
    }

    @Override
    @Transactional
    public void logout(DeveloperAuthorizer.Session session) {
        log.info("AUTH_LOGOUT developerId={}", session.developer.getId());
        LlDeveloper d = fresh(session);
        if (session.deviceId.equals(d.getDeviceId())) {
            d.setDeviceId(null);
            d.setFcmToken(null);
            d.setFcmTokenHash(null);
            d.setDeviceDate(Instant.now());
        }
        revoke(d);
        developers.save(d);
    }

    @Override
    @Transactional
    public LlDeveloper create(DeveloperAuthorizer.Session session, String username, String name, String code,
            String address) {
        log.info("AUTH_CREATE_DEVELOPER actorId={}", session.developer.getId());
        LlDeveloper admin = fresh(session);
        if (!"ADMIN".equals(admin.getUserRole()))
            throw new IngestException(HttpStatus.FORBIDDEN, "ADMIN_REQUIRED",
                    "Chỉ quản trị viên được cấp tài khoản Dev");
        String user = username.trim().toLowerCase(Locale.ROOT), mail = address.trim().toLowerCase(Locale.ROOT);
        if (developers.findByUsername(user).isPresent() || developers.findByCodeDeveloper(code.trim()).isPresent() ||
                developers.existsByEmailIgnoreCase(mail))
            throw new IngestException(HttpStatus.CONFLICT, "DEVELOPER_EXISTS",
                    "Tên đăng nhập, mã Dev hoặc email đã được sử dụng");
        LlDeveloper d = new LlDeveloper();
        d.setUsername(user);
        d.setNameDeveloper(name.trim());
        d.setCodeDeveloper(code.trim());
        d.setEmail(mail);
        d.setPasswordHash(passwords.encode("123456"));
        d.setUserRole("DEV");
        d.setStatus(1);
        d.setAuthVersion(0L);
        return developers.saveAndFlush(d);
    }

    private LlDeveloper fresh(DeveloperAuthorizer.Session session) {
        LlDeveloper d = developers.lockById(session.developer.getId()).orElseThrow(DeveloperAuthorizer::unauthorized);
        if (!Integer.valueOf(1).equals(d.getStatus()) || DeveloperAuthorizer.version(d) != session.version)
            throw DeveloperAuthorizer.unauthorized();
        return d;
    }

    private void prepare(LlDeveloper d, String purpose, String code) {
        String address = d.getEmail();
        if (address == null || !address.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+"))
            throw IngestException.invalid("Tài khoản chưa có email hợp lệ. Liên hệ quản trị viên.");
        Instant now = Instant.now();
        if (d.getOtpSentDate() != null && d.getOtpSentDate().plusSeconds(60).isAfter(now)) {
            int remaining = (int) Math.max(1,
                    (Duration.between(now, d.getOtpSentDate().plusSeconds(60)).toMillis() + 999) / 1000);
            throw new IngestException(HttpStatus.TOO_MANY_REQUESTS, "OTP_COOLDOWN",
                    "Vui lòng chờ " + remaining + " giây trước khi gửi lại mã", remaining);
        }
        d.setOtpPurpose(purpose);
        d.setOtpHash(auth.otpHash(purpose, d.getId(), code));
        d.setOtpExpiredDate(now.plusSeconds(600));
        d.setOtpSentDate(now);
        d.setOtpAttempts(0);
        developers.save(d);
    }

    private void verifyOtp(LlDeveloper d, String purpose, String code) {
        int attempts = d.getOtpAttempts() == null ? 0 : d.getOtpAttempts();
        if (d.getOtpHash() == null || !purpose.equals(d.getOtpPurpose()) || d.getOtpExpiredDate() == null ||
                !d.getOtpExpiredDate().isAfter(Instant.now()) || attempts >= 5)
            throw invalidOtp();
        d.setOtpAttempts(attempts + 1);
        boolean valid = MessageDigest.isEqual(d.getOtpHash().getBytes(StandardCharsets.UTF_8),
                auth.otpHash(purpose, d.getId(), code).getBytes(StandardCharsets.UTF_8));
        developers.save(d);
        if (!valid) throw invalidOtp();
    }

    private void replacePassword(LlDeveloper d, String password) {
        d.setPasswordHash(passwords.encode(password));
        d.setPasswordChangedDate(Instant.now());
        d.setEmailVerifiedDate(Instant.now());
        clearOtp(d);
        revoke(d);
        developers.save(d);
    }

    private void clearOtp(LlDeveloper d) {
        d.setOtpHash(null);
        d.setOtpPurpose(null);
        d.setOtpExpiredDate(null);
        d.setOtpAttempts(0);
    }

    private void revoke(LlDeveloper d) {
        d.setAuthVersion(DeveloperAuthorizer.version(d) + 1);
    }

    private boolean matches(String value, String hash) {
        if (value == null || value.getBytes(StandardCharsets.UTF_8).length > 72) return false;
        return passwords.matches(value,
                hash != null && hash.startsWith("{bcrypt}") ? hash.substring(8) : hash == null ? dummyHash : hash);
    }

    private static void validatePassword(String value) {
        if (value == null || value.getBytes(StandardCharsets.UTF_8).length > 72 ||
                !value.matches("(?s)(?=.*[a-z])(?=.*[A-Z])(?=.*[0-9]).{10,72}"))
            throw IngestException.invalid(
                    "Mật khẩu mới cần ít nhất 10 ký tự, gồm chữ hoa, chữ thường và số; tối đa 72 byte");
    }

    private static IngestException invalidOtp() {
        return new IngestException(HttpStatus.BAD_REQUEST, "INVALID_OTP",
                "Mã xác thực không đúng, đã hết hạn hoặc đã dùng hết 5 lần thử");
    }
}
