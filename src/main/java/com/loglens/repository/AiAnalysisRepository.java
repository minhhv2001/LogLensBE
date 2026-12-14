package com.loglens.repository;

import com.loglens.entity.AiAnalysisEntity;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AiAnalysisRepository extends JpaRepository<AiAnalysisEntity, Long> {
    Optional<AiAnalysisEntity> findByIdLog(Long idLog);
    boolean existsByIdLog(Long idLog);
}
