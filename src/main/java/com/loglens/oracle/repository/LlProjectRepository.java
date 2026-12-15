package com.loglens.oracle.repository;

import com.loglens.oracle.entity.LlProject;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import javax.persistence.LockModeType;
import java.util.List;
import java.util.Optional;

@Repository
public interface LlProjectRepository extends JpaRepository<LlProject, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from LlProject p where p.codeProject=:code and p.environment=:environment")
    Optional<LlProject> lockByCodeProject(@Param("code") String code,
            @Param("environment") String environment);

    List<LlProject> findByCodeProject(String codeProject);

    Optional<LlProject> findByCodeProjectAndEnvironment(String codeProject, String environment);

    boolean existsByCodeProject(String codeProject);

    List<LlProject> findByStatusOrderByCodeProjectAsc(Integer status);
}
