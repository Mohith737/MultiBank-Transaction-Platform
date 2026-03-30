package com.boot41.cardplatform.repository.card;

import com.boot41.cardplatform.entity.card.BinRuleEntity;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BinRuleRepository extends JpaRepository<BinRuleEntity, UUID> {
    List<BinRuleEntity> findByActiveTrue();
}
