package com.boot41.cardplatform.repository.transaction;

import com.boot41.cardplatform.entity.transaction.TransactionEntity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface TransactionRepository extends JpaRepository<TransactionEntity, UUID>, JpaSpecificationExecutor<TransactionEntity> {
    Optional<TransactionEntity> findByIdAndUser_Id(UUID id, UUID userId);
    Optional<TransactionEntity> findByStripePaymentIntentId(String stripePaymentIntentId);
}
