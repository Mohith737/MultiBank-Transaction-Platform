package com.boot41.cardplatform.repository.limits;

import com.boot41.cardplatform.entity.limits.SpendingLimitEntity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SpendingLimitRepository extends JpaRepository<SpendingLimitEntity, UUID> {

    Optional<SpendingLimitEntity> findByUser_IdAndCurrency(UUID userId, String currency);

    Optional<SpendingLimitEntity> findFirstByUser_IdOrderByUpdatedAtDesc(UUID userId);
}
