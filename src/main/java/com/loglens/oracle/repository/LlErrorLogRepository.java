package com.loglens.oracle.repository;

import com.loglens.oracle.entity.LlErrorLog;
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
public interface LlErrorLogRepository extends JpaRepository<LlErrorLog, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from LlErrorLog e where e.id=:id")
    Optional<LlErrorLog> findByIdForUpdate(@Param("id") Long id);

    Optional<LlErrorLog> findByIdProjectAndCodeEvent(Long idProject, String codeEvent);

    Page<LlErrorLog> findByIdProject(Long idProject, Pageable pageable);

    Page<LlErrorLog> findByStatus(Integer status, Pageable pageable);

    @Query("select e.status,count(e.id) from LlErrorLog e where e.idAssignedDeveloper=:developerId and e.isSimulated=0 and e.status in (2,3) group by e.status")
    List<Object[]> countWorkByAssignedDeveloper(
            @Param("developerId") Long developerId);
}
