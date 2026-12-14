package com.loglens.oracle.repository;

import com.loglens.oracle.entity.LlProject;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface LlProjectRepository extends JpaRepository<LlProject, Long> {
    Optional<LlProject> findByCodeProject(String codeProject);
    boolean existsByCodeProject(String codeProject);
    List<LlProject> findByStatusOrderByCodeProjectAsc(Integer status);
}
