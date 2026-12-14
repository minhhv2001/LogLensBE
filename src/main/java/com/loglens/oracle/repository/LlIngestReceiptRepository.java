package com.loglens.oracle.repository;

import com.loglens.oracle.entity.LlIngestReceipt;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface LlIngestReceiptRepository extends JpaRepository<LlIngestReceipt,LlIngestReceipt.Key> {
    Optional<LlIngestReceipt> findByIdProjectAndCodeEvent(Long idProject,String codeEvent);
}
