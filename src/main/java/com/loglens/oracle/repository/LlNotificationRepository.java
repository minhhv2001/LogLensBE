package com.loglens.oracle.repository;

import com.loglens.oracle.entity.LlNotification;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

@Repository
public interface LlNotificationRepository extends JpaRepository<LlNotification, Long> {
    Page<LlNotification> findByIdDeveloperOrderByCreatedDateDesc(Long idDeveloper, Pageable pageable);
    Optional<LlNotification> findByIdAndIdDeveloper(Long id, Long idDeveloper);
    long countByIdDeveloperAndReadDateIsNull(Long idDeveloper);

    @Query("select n from LlNotification n where n.statusPush = 'PENDING' and n.nextPushDate <= :now"
            + " and n.countPush < :maxAttempts order by n.nextPushDate asc, n.id asc")
    Page<LlNotification> findPendingPush(@Param("now") Instant now,
            @Param("maxAttempts") Integer maxAttempts, Pageable pageable);

    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update LlNotification n set n.readDate = coalesce(n.readDate, :readDate),"
            + " n.modifiedDate = :readDate where n.id = :id and n.idDeveloper = :idDeveloper")
    int markAsRead(@Param("id") Long id, @Param("idDeveloper") Long idDeveloper, @Param("readDate") Instant readDate);
}
