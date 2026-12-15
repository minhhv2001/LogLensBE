package com.loglens.oracle.repository;

import com.loglens.oracle.entity.LlAnalysisJob;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import javax.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;

@Repository
public interface LlAnalysisJobRepository extends JpaRepository<LlAnalysisJob, Long> {
    Optional<LlAnalysisJob> findByIdLog(Long idLog);

    // Listing only; the worker must claim a job in a transaction, not process every listed row.
    @Query("select j from LlAnalysisJob j where j.status in ('PENDING', 'RETRY_WAIT')"
            + " and j.readyDate <= :now and j.countAttempt < j.maxAttempt"
            + " order by j.readyDate asc, j.createdDate asc, j.id asc")
    Page<LlAnalysisJob> findReady(@Param("now") Instant now, Pageable pageable);

    @Query("select j from LlAnalysisJob j where ((j.status in ('PENDING','RETRY_WAIT') and j.readyDate <= :now)"
            + " or (j.status = 'PROCESSING' and (j.lockExpiredDate is null or j.lockExpiredDate <= :now)))"
            + " order by j.readyDate asc, j.id asc")
    Page<LlAnalysisJob> findClaimable(@Param("now") Instant now, Pageable pageable);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Transactional(propagation = Propagation.MANDATORY)
    @Query("update LlAnalysisJob j set j.status='PROCESSING', j.countAttempt=j.countAttempt+1,"
            + " j.lockedBy=:worker, j.lockToken=:token, j.lockedDate=:now, j.lockExpiredDate=:expires,"
            + " j.modifiedDate=:now where j.id=:id and j.countAttempt < j.maxAttempt"
            + " and ((j.status in ('PENDING','RETRY_WAIT') and j.readyDate <= :now)"
            + " or (j.status='PROCESSING' and (j.lockExpiredDate is null or j.lockExpiredDate <= :now)))")
    int claim(@Param("id") Long id, @Param("worker") String worker, @Param("token") String token,
            @Param("now") Instant now, @Param("expires") Instant expires);

    // Completion/fencing: an outer service transaction must own the lock until commit.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Transactional(propagation = Propagation.MANDATORY)
    @Query("select j from LlAnalysisJob j where j.id = :id")
    Optional<LlAnalysisJob> findByIdForUpdate(@Param("id") Long id);
}
