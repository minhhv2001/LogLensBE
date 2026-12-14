package com.loglens.repository;

import com.loglens.entity.ErrorLogEntity;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ErrorLogRepository extends JpaRepository<ErrorLogEntity, Long>, JpaSpecificationExecutor<ErrorLogEntity> {
    String FILTER = " from ErrorLogEntity e where (:idProject is null or e.idProject = :idProject)"
            + " and (:status is null or e.status = :status)"
            + " and (:fromDate is null or coalesce(e.occurredDate, e.receivedDate) >= :fromDate)"
            + " and (:toDate is null or coalesce(e.occurredDate, e.receivedDate) <= :toDate)";
    String ANALYZED = " and exists (select a.id from AiAnalysisEntity a where a.idLog = e.id)";
    String ORDER = " order by coalesce(e.occurredDate, e.receivedDate) desc, e.id desc";

    Optional<ErrorLogEntity> findByIdProjectAndCodeEvent(Long idProject, String codeEvent);
    Page<ErrorLogEntity> findByIdProject(Long idProject, Pageable pageable);
    Page<ErrorLogEntity> findByStatus(Integer status, Pageable pageable);

    @Query(value = "select e" + FILTER + ORDER, countQuery = "select count(e)" + FILTER)
    Page<ErrorLogEntity> search(@Param("idProject") Long idProject, @Param("status") Integer status,
            @Param("fromDate") Instant fromDate, @Param("toDate") Instant toDate, Pageable pageable);

    @Query(value = "select e" + FILTER + ANALYZED + ORDER, countQuery = "select count(e)" + FILTER + ANALYZED)
    Page<ErrorLogEntity> searchAnalyzed(@Param("idProject") Long idProject, @Param("status") Integer status,
            @Param("fromDate") Instant fromDate, @Param("toDate") Instant toDate, Pageable pageable);
}
