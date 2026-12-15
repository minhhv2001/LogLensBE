package com.loglens.oracle.repository;

import com.loglens.oracle.entity.LlNotification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;

@Repository
public interface LlNotificationRepository extends JpaRepository<LlNotification, Long> {
    @Query("select n from LlNotification n where n.statusPush='PENDING' and n.nextPushDate<=:now order by n.nextPushDate asc,n.id asc")
    Page<LlNotification> findPushClaimable(@Param("now") Instant now, Pageable pageable);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Transactional(propagation = Propagation.MANDATORY)
    @Query("update LlNotification n set n.statusPush='FAILED',n.errorPush='PUSH_ATTEMPTS_EXHAUSTED',n.modifiedDate=:now"
            + " where n.id=:id and n.statusPush='PENDING' and n.nextPushDate<=:now and n.countPush>=:maximum")
    int retireExhaustedPush(@Param("id") Long id, @Param("now") Instant now, @Param("maximum") Integer maximum);

    boolean existsByIdDeveloperAndKeyDedupe(Long idDeveloper, String keyDedupe);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Transactional(propagation = Propagation.MANDATORY)
    @Query("update LlNotification n set n.countPush=n.countPush+1, n.nextPushDate=:expires, n.modifiedDate=:now"
            + " where n.id=:id and n.statusPush='PENDING' and n.nextPushDate<=:now and n.countPush<:maximum")
    int claimPush(@Param("id") Long id, @Param("now") Instant now, @Param("expires") Instant expires,
            @Param("maximum") Integer maximum);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Transactional(propagation = Propagation.MANDATORY)
    @Query("update LlNotification n set n.statusPush=:status,n.nextPushDate=:next,n.pushDate=:sent,"
            + " n.errorPush=:error,n.modifiedDate=:now where n.id=:id and n.statusPush='PENDING'"
            + " and n.countPush=:attempt and n.nextPushDate=:lease")
    int finishPush(@Param("id") Long id, @Param("attempt") Integer attempt, @Param("lease") Instant lease,
            @Param("status") String status, @Param("next") Instant next, @Param("sent") Instant sent,
            @Param("error") String error, @Param("now") Instant now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Transactional(propagation = Propagation.MANDATORY)
    @Query("update LlNotification n set n.statusPush=:status,n.nextPushDate=:next,n.pushDate=:sent,"
            + " n.errorPush=:error,n.modifiedDate=:now where n.id=:id and n.statusPush='PENDING'"
            + " and n.countPush=:attempt and n.nextPushDate=:lease and n.title=:title")
    int finishPush(@Param("id") Long id, @Param("attempt") Integer attempt, @Param("lease") Instant lease,
            @Param("status") String status, @Param("next") Instant next, @Param("sent") Instant sent,
            @Param("error") String error, @Param("now") Instant now, @Param("title") String title);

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
