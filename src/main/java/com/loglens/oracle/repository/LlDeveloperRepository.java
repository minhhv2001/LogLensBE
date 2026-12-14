package com.loglens.oracle.repository;

import com.loglens.oracle.entity.LlDeveloper;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface LlDeveloperRepository extends JpaRepository<LlDeveloper, Long> {
    org.springframework.data.domain.Page<LlDeveloper> findByStatusOrderByIdAsc(Integer status, org.springframework.data.domain.Pageable pageable);
    @org.springframework.data.jpa.repository.Lock(javax.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select d from LlDeveloper d where d.id=:id")
    Optional<LlDeveloper> lockById(@org.springframework.data.repository.query.Param("id")Long id);
    java.util.List<LlDeveloper> findByEmailIgnoreCaseAndStatus(String email,Integer status);
    boolean existsByEmailIgnoreCase(String email);
    boolean existsByEmailIgnoreCaseAndIdNot(String email,Long id);
    Optional<LlDeveloper> findByUsername(String username);
    Optional<LlDeveloper> findByUsernameAndStatus(String username, Integer status);
    Optional<LlDeveloper> findByCodeDeveloper(String codeDeveloper);
    Optional<LlDeveloper> findByDeviceId(String deviceId);
    Optional<LlDeveloper> findByFcmTokenHash(String fcmTokenHash);
}
