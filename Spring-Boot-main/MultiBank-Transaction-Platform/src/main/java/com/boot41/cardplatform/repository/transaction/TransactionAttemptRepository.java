package com.boot41.cardplatform.repository.transaction;

import com.boot41.cardplatform.entity.transaction.TransactionAttemptEntity;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TransactionAttemptRepository extends JpaRepository<TransactionAttemptEntity, UUID> {
}
