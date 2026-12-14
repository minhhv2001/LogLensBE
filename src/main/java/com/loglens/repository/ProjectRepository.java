package com.loglens.repository;

import com.loglens.entity.ProjectEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProjectRepository extends JpaRepository<ProjectEntity, Long> {
    Optional<ProjectEntity> findByCodeProject(String codeProject);
    boolean existsByCodeProject(String codeProject);
    List<ProjectEntity> findByStatusOrderByCodeProjectAsc(Integer status);
}
