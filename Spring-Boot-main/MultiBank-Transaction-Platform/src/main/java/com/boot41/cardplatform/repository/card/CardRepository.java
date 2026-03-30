package com.boot41.cardplatform.repository.card;

import com.boot41.cardplatform.entity.card.CardEntity;
import com.boot41.cardplatform.entity.card.CardStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CardRepository extends JpaRepository<CardEntity, UUID> {
    boolean existsByUserIdAndCardFingerprintHashAndStatus(UUID userId, String cardFingerprintHash, CardStatus status);
    Optional<CardEntity> findByIdAndUser_Id(UUID id, UUID userId);
    Optional<CardEntity> findByIdAndUser_IdAndStatus(UUID id, UUID userId, CardStatus status);
    List<CardEntity> findByUser_IdOrderByCreatedAtDesc(UUID userId);

    @Modifying
    @Query("""
            update CardEntity c
               set c.defaultCard = false
             where c.user.id = :userId
               and c.status = :status
               and c.defaultCard = true
            """)
    int clearDefaultForUser(@Param("userId") UUID userId, @Param("status") CardStatus status);
}
