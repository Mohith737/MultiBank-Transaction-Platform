package com.boot41.cardplatform.repository.dispute;

import com.boot41.cardplatform.entity.dispute.DisputeEvidenceEntity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DisputeEvidenceRepository extends JpaRepository<DisputeEvidenceEntity, UUID> {
    Optional<DisputeEvidenceEntity> findByDispute_Id(UUID disputeId);
}
