package com.loglens.repository;

import com.loglens.entity.DeveloperEntity;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DeveloperRepository extends JpaRepository<DeveloperEntity, Long> {
    Optional<DeveloperEntity> findByUsername(String username);
    Optional<DeveloperEntity> findByUsernameAndStatus(String username, Integer status);
    Optional<DeveloperEntity> findByCodeDeveloper(String codeDeveloper);
    Optional<DeveloperEntity> findByDeviceId(String deviceId);
    Optional<DeveloperEntity> findByFcmTokenHash(String fcmTokenHash);
}
