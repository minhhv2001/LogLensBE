package com.loglens.oracle.repository;

import com.loglens.oracle.entity.LlErrorLog;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface LlErrorLogRepository extends JpaRepository<LlErrorLog, Long> {
    @org.springframework.data.jpa.repository.Lock(javax.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select e from LlErrorLog e where e.id=:id")
    Optional<LlErrorLog> findByIdForUpdate(@org.springframework.data.repository.query.Param("id")Long id);
    Optional<LlErrorLog> findByIdProjectAndCodeEvent(Long idProject, String codeEvent);
    Page<LlErrorLog> findByIdProject(Long idProject, Pageable pageable);
    Page<LlErrorLog> findByStatus(Integer status, Pageable pageable);
    @org.springframework.data.jpa.repository.Query("select e.status,count(e.id) from LlErrorLog e where e.idAssignedDeveloper=:developerId and e.isSimulated=0 and e.status in (2,3) group by e.status")
    java.util.List<Object[]> countWorkByAssignedDeveloper(@org.springframework.data.repository.query.Param("developerId")Long developerId);
}
