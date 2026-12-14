package com.loglens.repository;

import com.loglens.entity.NotificationEntity;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface NotificationRepository extends JpaRepository<NotificationEntity, Long> {
    Page<NotificationEntity> findByIdDeveloperOrderByCreatedDateDesc(Long idDeveloper, Pageable pageable);
    Optional<NotificationEntity> findByIdAndIdDeveloper(Long id, Long idDeveloper);
    long countByIdDeveloperAndReadDateIsNull(Long idDeveloper);

    @Query("select n from NotificationEntity n where n.statusPush = 'PENDING' and n.nextPushDate <= :now"
            + " and n.countPush < :maxAttempts order by n.nextPushDate asc, n.id asc")
    Page<NotificationEntity> findPendingPush(@Param("now") Instant now,
            @Param("maxAttempts") Integer maxAttempts, Pageable pageable);

    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update NotificationEntity n set n.readDate = coalesce(n.readDate, :readDate),"
            + " n.modifiedDate = :readDate where n.id = :id and n.idDeveloper = :idDeveloper")
    int markAsRead(@Param("id") Long id, @Param("idDeveloper") Long idDeveloper, @Param("readDate") Instant readDate);
}
