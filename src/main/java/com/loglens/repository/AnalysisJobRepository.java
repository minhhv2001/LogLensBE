package com.loglens.repository;

import com.loglens.entity.AnalysisJobEntity;
import java.time.Instant;
import java.util.Optional;
import javax.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

public interface AnalysisJobRepository extends JpaRepository<AnalysisJobEntity, Long> {
    Optional<AnalysisJobEntity> findByIdLog(Long idLog);

    // Listing only; the worker must claim a job in a transaction, not process every listed row.
    @Query("select j from AnalysisJobEntity j where j.status in ('PENDING', 'RETRY_WAIT')"
            + " and j.readyDate <= :now and j.countAttempt < j.maxAttempt"
            + " order by j.readyDate asc, j.createdDate asc, j.id asc")
    Page<AnalysisJobEntity> findReady(@Param("now") Instant now, Pageable pageable);

    // Completion/fencing: an outer service transaction must own the lock until commit.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Transactional(propagation = Propagation.MANDATORY)
    @Query("select j from AnalysisJobEntity j where j.id = :id")
    Optional<AnalysisJobEntity> findByIdForUpdate(@Param("id") Long id);
}
