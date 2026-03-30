package com.boot41.cardplatform.repository.dispute;

import com.boot41.cardplatform.entity.dispute.DisputeEntity;
import com.boot41.cardplatform.entity.dispute.DisputeStatus;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DisputeRepository extends JpaRepository<DisputeEntity, UUID> {
    Optional<DisputeEntity> findByIdAndUser_Id(UUID id, UUID userId);
    Optional<DisputeEntity> findByStripeDisputeId(String stripeDisputeId);
    boolean existsByTransaction_IdAndStatusNotIn(UUID transactionId, Collection<DisputeStatus> statuses);
    Optional<DisputeEntity> findFirstByTransaction_IdAndStatusNotIn(UUID transactionId, Collection<DisputeStatus> statuses);
}
