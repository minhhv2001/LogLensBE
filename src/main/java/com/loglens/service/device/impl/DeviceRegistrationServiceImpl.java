package com.loglens.service.device.impl;

import com.loglens.config.authentication.DeveloperAuthorizer;
import com.loglens.config.exception.IngestException;
import com.loglens.oracle.dao.DeveloperDeviceDao;
import com.loglens.oracle.entity.LlDeveloper;
import com.loglens.oracle.repository.LlDeveloperRepository;
import com.loglens.service.device.DeviceRegistrationService;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

@Service("deviceRegistrationService")
@Log4j2
public class DeviceRegistrationServiceImpl implements DeviceRegistrationService {
    private final LlDeveloperRepository developers;
    private final DeveloperDeviceDao dao;

    public DeviceRegistrationServiceImpl(LlDeveloperRepository developers, DeveloperDeviceDao dao) {
        this.developers = developers;
        this.dao = dao;
    }

    @Override
    @Transactional
    public void register(DeveloperAuthorizer.Session session, String installation, String token) {
        log.info("REGISTER_FCM_DEVICE developerId={}", session.developer.getId());
        if (!session.deviceId.equals(installation))
            throw IngestException.invalid("installationId không khớp thiết bị đăng nhập");
        String hash = hash(token);
        Set<Long> ids = new TreeSet<>();
        ids.add(session.developer.getId());
        developers.findByDeviceId(installation).ifPresent(d -> ids.add(d.getId()));
        developers.findByFcmTokenHash(hash).ifPresent(d -> ids.add(d.getId()));
        Map<Long, LlDeveloper> locked = new LinkedHashMap<>();
        for (Long id : ids) {
            LlDeveloper d = dao.lock(id);
            if (d != null) {
                dao.refresh(d);
                locked.put(id, d);
            }
        }
        LlDeveloper current = locked.get(session.developer.getId());
        check(current, session);
        // Account switches on the same installation detach the previous binding before writing the new unique values.
        for (LlDeveloper previous : locked.values())
            if (!previous.getId().equals(current.getId()) &&
                    (installation.equals(previous.getDeviceId()) || hash.equals(previous.getFcmTokenHash())))
                clear(previous);
        dao.flush();
        if (installation.equals(current.getDeviceId()) && hash.equals(current.getFcmTokenHash()) &&
                token.equals(current.getFcmToken()))
            return;
        current.setDeviceId(installation);
        current.setFcmToken(token);
        current.setFcmTokenHash(hash);
        current.setDeviceDate(Instant.now());
        developers.saveAndFlush(current);
    }

    @Override
    @Transactional
    public void remove(DeveloperAuthorizer.Session session, String installation) {
        log.info("REMOVE_FCM_DEVICE developerId={}", session.developer.getId());
        if (!session.deviceId.equals(installation))
            throw IngestException.invalid("Chỉ được hủy thiết bị đang đăng nhập");
        LlDeveloper current = dao.lock(session.developer.getId());
        if (current != null) dao.refresh(current);
        check(current, session);
        if (installation.equals(current.getDeviceId())) {
            clear(current);
            developers.saveAndFlush(current);
        }
    }

    private void check(LlDeveloper current, DeveloperAuthorizer.Session session) {
        if (current == null || !Integer.valueOf(1).equals(current.getStatus()) ||
                DeveloperAuthorizer.version(current) != session.version)
            throw DeveloperAuthorizer.unauthorized();
    }

    private void clear(LlDeveloper developer) {
        developer.setDeviceId(null);
        developer.setFcmToken(null);
        developer.setFcmTokenHash(null);
        developer.setDeviceDate(Instant.now());
    }

    private String hash(String token) {
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder();
            for (byte b : bytes)
                out.append(Character.forDigit((b >>> 4) & 15, 16)).append(Character.forDigit(b & 15, 16));
            return out.toString();
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
