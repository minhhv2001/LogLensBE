package com.loglens.oracle.repository;

import com.loglens.oracle.entity.LlAiAnalysis;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface LlAiAnalysisRepository extends JpaRepository<LlAiAnalysis, Long> {
    Optional<LlAiAnalysis> findByIdLog(Long idLog);

    boolean existsByIdLog(Long idLog);
}
