package com.loglens.oracle.repository;

import com.loglens.oracle.entity.LlDeveloper;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import javax.persistence.LockModeType;
import java.util.List;
import java.util.Optional;

@Repository
public interface LlDeveloperRepository extends JpaRepository<LlDeveloper, Long> {
    @Query("select d.id,d.nameDeveloper,d.email,d.gitEmails from LlDeveloper d")
    List<Object[]> findCodeAuthorIdentities();

    Page<LlDeveloper> findByStatusOrderByIdAsc(Integer status,
            Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from LlDeveloper d where d.id=:id")
    Optional<LlDeveloper> lockById(@Param("id") Long id);

    List<LlDeveloper> findByEmailIgnoreCaseAndStatus(String email, Integer status);

    boolean existsByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCaseAndIdNot(String email, Long id);

    Optional<LlDeveloper> findByUsername(String username);

    Optional<LlDeveloper> findByUsernameAndStatus(String username, Integer status);

    Optional<LlDeveloper> findByCodeDeveloper(String codeDeveloper);

    Optional<LlDeveloper> findByDeviceId(String deviceId);

    Optional<LlDeveloper> findByFcmTokenHash(String fcmTokenHash);
}
