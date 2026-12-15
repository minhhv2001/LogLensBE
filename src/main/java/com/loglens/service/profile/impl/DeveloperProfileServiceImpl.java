package com.loglens.service.profile.impl;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.loglens.config.authentication.DeveloperAuthorizer;
import com.loglens.config.exception.IngestException;
import com.loglens.oracle.entity.LlDeveloper;
import com.loglens.oracle.repository.LlDeveloperRepository;
import com.loglens.oracle.repository.LlErrorLogRepository;
import com.loglens.service.profile.DeveloperProfileService;
import lombok.extern.log4j.Log4j2;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Iterator;
import java.util.Locale;

@Service("developerProfileService")
@Log4j2
public class DeveloperProfileServiceImpl implements DeveloperProfileService {
    private static final int MAX_IMAGE_BYTES = 96 * 1024;
    private final LlDeveloperRepository developers;
    private final LlErrorLogRepository errors;
    private final DeveloperAuthorizer auth;

    public DeveloperProfileServiceImpl(LlDeveloperRepository developers, LlErrorLogRepository errors,
            DeveloperAuthorizer auth) {
        this.developers = developers;
        this.errors = errors;
        this.auth = auth;
    }

    @Override
    @Transactional(readOnly = true)
    public ObjectNode get(DeveloperAuthorizer.Session session) {
        LlDeveloper developer = developers.findById(session.developer.getId())
                .orElseThrow(DeveloperAuthorizer::unauthorized);
        check(developer, session);
        return result(developer);
    }

    @Override
    @Transactional
    public ObjectNode update(DeveloperAuthorizer.Session session, String name, String phone, String email) {
        String display = name.trim().replaceAll("\\s+", " ");
        String number = phone.trim().replaceAll("[\\s().-]", "");
        if (display.isEmpty() || display.getBytes(StandardCharsets.UTF_8).length > 500)
            throw IngestException.invalid("Họ tên không được trống và tối đa 500 byte UTF-8");
        if (!number.isEmpty() && !number.matches("\\+?[0-9]{7,15}"))
            throw IngestException.invalid("Số điện thoại cần 7 đến 15 chữ số, có thể bắt đầu bằng +");
        LlDeveloper developer = locked(session);
        String address = email == null ? developer.getEmail() : email.trim().toLowerCase(Locale.ROOT);
        if (email != null && (address.isEmpty() || address.getBytes(StandardCharsets.UTF_8).length > 255 ||
                !address.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")))
            throw IngestException.invalid("Nhập email hợp lệ, tối đa 255 byte UTF-8");
        boolean emailChanged = email != null &&
                !address.equalsIgnoreCase(developer.getEmail() == null ? "" : developer.getEmail().trim());
        if (emailChanged) {
            if (developers.existsByEmailIgnoreCaseAndIdNot(address, developer.getId()))
                throw new IngestException(HttpStatus.CONFLICT, "EMAIL_EXISTS",
                        "Email đã được sử dụng bởi tài khoản khác");
            developer.setEmail(address);
            developer.setEmailVerifiedDate(null);
            developer.setOtpHash(null);
            developer.setOtpPurpose(null);
            developer.setOtpExpiredDate(null);
            developer.setOtpAttempts(0);
            developer.setAuthVersion(DeveloperAuthorizer.version(developer) + 1);
        }
        developer.setNameDeveloper(display);
        developer.setPhoneNumber(number.isEmpty() ? null : number);
        try {
            developers.saveAndFlush(developer);
        } catch (DataIntegrityViolationException duplicate) {
            if (emailChanged) throw new IngestException(HttpStatus.CONFLICT, "EMAIL_EXISTS",
                    "Email đã được sử dụng bởi tài khoản khác");
            throw duplicate;
        }
        ObjectNode response = result(developer);
        if (emailChanged) response.set("session", auth.issue(developer, session.deviceId, session.expiresAt));
        log.info("DEVELOPER_PROFILE_UPDATED developerId={} emailChanged={}", developer.getId(), emailChanged);
        return response;
    }

    @Override
    @Transactional
    public ObjectNode avatar(DeveloperAuthorizer.Session session, String image) {
        String normalized = image.trim().isEmpty() ? null : normalizeAvatar(image);
        LlDeveloper developer = locked(session);
        developer.setAvatarImage(normalized);
        developers.saveAndFlush(developer);
        log.info("DEVELOPER_AVATAR_UPDATED developerId={} hasImage={}", developer.getId(), normalized != null);
        return result(developer);
    }

    private LlDeveloper locked(DeveloperAuthorizer.Session session) {
        LlDeveloper developer = developers.lockById(session.developer.getId())
                .orElseThrow(DeveloperAuthorizer::unauthorized);
        check(developer, session);
        return developer;
    }

    private void check(LlDeveloper developer, DeveloperAuthorizer.Session session) {
        if (!Integer.valueOf(1).equals(developer.getStatus()) ||
                DeveloperAuthorizer.version(developer) != session.version) throw DeveloperAuthorizer.unauthorized();
    }

    private ObjectNode result(LlDeveloper developer) {
        ObjectNode response = auth.profile(developer);
        long resolved = 0, inProgress = 0;
        for (Object[] row : errors.countWorkByAssignedDeveloper(developer.getId())) {
            int state = ((Number) row[0]).intValue();
            long count = ((Number) row[1]).longValue();
            if (state == 3) resolved = count;
            else if (state == 2) inProgress = count;
        }
        response.put("resolvedCount", resolved);
        response.put("inProgressCount", inProgress);
        return response;
    }

    private String normalizeAvatar(String image) {
        String jpeg = "data:image/jpeg;base64,", png = "data:image/png;base64,";
        String prefix = image.startsWith(jpeg) ? jpeg : image.startsWith(png) ? png : null;
        if (prefix == null) throw IngestException.invalid("Ảnh đại diện cần định dạng JPEG hoặc PNG");
        ImageReader reader = null;
        try {
            byte[] bytes = Base64.getDecoder().decode(image.substring(prefix.length()));
            if (bytes.length == 0 || bytes.length > MAX_IMAGE_BYTES)
                throw IngestException.invalid("Ảnh đại diện tối đa 96 KB");
            try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
                Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
                if (!readers.hasNext()) throw IngestException.invalid("Ảnh đại diện không hợp lệ");
                reader = readers.next();
                reader.setInput(input, true, true);
                String format = reader.getFormatName();
                if (!"JPEG".equalsIgnoreCase(format) && !"PNG".equalsIgnoreCase(format))
                    throw IngestException.invalid("Ảnh đại diện không hợp lệ");
                int width = reader.getWidth(0), height = reader.getHeight(0);
                if (width < 1 || height < 1 || width > 512 || height > 512)
                    throw IngestException.invalid("Kích thước ảnh tối đa 512 x 512 pixel");
                BufferedImage source = reader.read(0), rgb = new BufferedImage(width, height,
                        BufferedImage.TYPE_INT_RGB);
                Graphics2D graphics = rgb.createGraphics();
                try {
                    graphics.setColor(Color.WHITE);
                    graphics.fillRect(0, 0, width, height);
                    graphics.drawImage(source, 0, 0, null);
                } finally {
                    graphics.dispose();
                }
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                if (!ImageIO.write(rgb, "jpeg", output) || output.size() > MAX_IMAGE_BYTES)
                    throw IngestException.invalid("Ảnh đại diện quá lớn sau khi chuẩn hóa");
                return jpeg + Base64.getEncoder().encodeToString(output.toByteArray());
            }
        } catch (IngestException invalid) {
            throw invalid;
        } catch (IOException | IllegalArgumentException invalid) {
            throw IngestException.invalid("Không đọc được ảnh đại diện. Chọn ảnh JPEG hoặc PNG khác.");
        } finally {
            if (reader != null) reader.dispose();
        }
    }
}
