package com.loglens.service;

import lombok.extern.log4j.Log4j2;

import com.loglens.exception.IngestException;
import com.loglens.oracle.entity.LlDeveloper;
import com.loglens.oracle.repository.LlDeveloperRepository;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;
import javax.persistence.*;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Log4j2
public class DeviceRegistrationService {
    private final LlDeveloperRepository developers;
    private final EntityManager em;

    public DeviceRegistrationService(LlDeveloperRepository developers, EntityManager em) {
        this.developers = developers;
        this.em = em;
    }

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
            LlDeveloper d = em.find(LlDeveloper.class, id, LockModeType.PESSIMISTIC_WRITE);
            if (d != null) {
                em.refresh(d, LockModeType.PESSIMISTIC_WRITE);
                locked.put(id, d);
            }
        }
        LlDeveloper current = locked.get(session.developer.getId());
        check(current, session);
        // Account switches on the same installation detach the previous binding before writing the new unique values.
        for (LlDeveloper previous : locked.values())
            if (!previous.getId().equals(current.getId()) && (installation.equals(previous.getDeviceId()) || hash.equals(previous.getFcmTokenHash())))
                clear(previous);
        em.flush();
        if (installation.equals(current.getDeviceId()) && hash.equals(current.getFcmTokenHash()) && token.equals(current.getFcmToken()))
            return;
        current.setDeviceId(installation);
        current.setFcmToken(token);
        current.setFcmTokenHash(hash);
        current.setDeviceDate(Instant.now());
        developers.saveAndFlush(current);
    }

    @Transactional
    public void remove(DeveloperAuthorizer.Session session, String installation) {
        log.info("REMOVE_FCM_DEVICE developerId={}", session.developer.getId());
        if (!session.deviceId.equals(installation))
            throw IngestException.invalid("Chỉ được hủy thiết bị đang đăng nhập");
        LlDeveloper current = em.find(LlDeveloper.class, session.developer.getId(), LockModeType.PESSIMISTIC_WRITE);
        if (current != null) em.refresh(current, LockModeType.PESSIMISTIC_WRITE);
        check(current, session);
        if (installation.equals(current.getDeviceId())) {
            clear(current);
            developers.saveAndFlush(current);
        }
    }

    private void check(LlDeveloper current, DeveloperAuthorizer.Session session) {
        if (current == null || !Integer.valueOf(1).equals(current.getStatus()) || DeveloperAuthorizer.version(current) != session.version)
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
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
