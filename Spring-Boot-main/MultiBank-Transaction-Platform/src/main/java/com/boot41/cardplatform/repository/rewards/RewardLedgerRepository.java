package com.boot41.cardplatform.repository.rewards;

import com.boot41.cardplatform.entity.rewards.RewardLedgerEntity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RewardLedgerRepository extends JpaRepository<RewardLedgerEntity, UUID> {

    @Query("""
            select coalesce(sum(r.pointsDelta), 0)
            from RewardLedgerEntity r
            where r.user.id = :userId
            """)
    Integer sumPointsByUserId(@Param("userId") UUID userId);

    Page<RewardLedgerEntity> findByUser_IdOrderByCreatedAtDesc(UUID userId, Pageable pageable);

    boolean existsByStripeEventId(String stripeEventId);

    Optional<RewardLedgerEntity> findFirstByUser_IdOrderByCreatedAtDesc(UUID userId);
}
