package com.boot41.cardplatform.repository.card;

import com.boot41.cardplatform.entity.card.BankPartnerEntity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BankPartnerRepository extends JpaRepository<BankPartnerEntity, UUID> {
    Optional<BankPartnerEntity> findByPartnerCodeAndActiveTrue(String partnerCode);
}
