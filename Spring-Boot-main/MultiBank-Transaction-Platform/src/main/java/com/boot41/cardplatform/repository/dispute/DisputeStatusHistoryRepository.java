package com.boot41.cardplatform.repository.dispute;

import com.boot41.cardplatform.entity.dispute.DisputeStatusHistoryEntity;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DisputeStatusHistoryRepository extends JpaRepository<DisputeStatusHistoryEntity, UUID> {
    List<DisputeStatusHistoryEntity> findByDispute_IdOrderByOccurredAtAscCreatedAtAsc(UUID disputeId);
}
