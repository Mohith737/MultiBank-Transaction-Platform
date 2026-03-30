package com.boot41.cardplatform.repository.onboarding;

import com.boot41.cardplatform.entity.onboarding.KycCaseEntity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface KycCaseRepository extends JpaRepository<KycCaseEntity, UUID> {
    Optional<KycCaseEntity> findTopByUserIdOrderByCreatedAtDesc(UUID userId);
    Optional<KycCaseEntity> findByProviderRefId(String providerRefId);
}
