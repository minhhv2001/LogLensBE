package com.loglens.oracle.repository;

import com.loglens.oracle.entity.LlProject;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface LlProjectRepository extends JpaRepository<LlProject, Long> {
    @org.springframework.data.jpa.repository.Lock(javax.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select p from LlProject p where p.codeProject=:code and p.environment=:environment")
    Optional<LlProject> lockByCodeProject(@org.springframework.data.repository.query.Param("code")String code,@org.springframework.data.repository.query.Param("environment")String environment);
    List<LlProject> findByCodeProject(String codeProject);
    Optional<LlProject> findByCodeProjectAndEnvironment(String codeProject,String environment);
    boolean existsByCodeProject(String codeProject);
    List<LlProject> findByStatusOrderByCodeProjectAsc(Integer status);
}
