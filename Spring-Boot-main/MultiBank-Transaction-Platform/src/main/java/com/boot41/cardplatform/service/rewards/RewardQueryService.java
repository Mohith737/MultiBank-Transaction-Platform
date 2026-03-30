package com.boot41.cardplatform.service.rewards;

import com.boot41.cardplatform.dto.rewards.RewardBalanceResponse;
import com.boot41.cardplatform.dto.rewards.RewardLedgerItemResponse;
import com.boot41.cardplatform.dto.rewards.RewardLedgerResponse;
import com.boot41.cardplatform.entity.rewards.RewardLedgerEntity;
import com.boot41.cardplatform.integration.redis.rewards.RewardPointsStore;
import com.boot41.cardplatform.repository.rewards.RewardLedgerRepository;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class RewardQueryService {

    private final RewardLedgerRepository rewardLedgerRepository;
    private final RewardPointsStore rewardPointsStore;

    @Transactional(readOnly = true)
    public RewardBalanceResponse getBalance(UUID userId) {
        int balance = rewardPointsStore.currentBalance(userId);
        if (balance == 0) {
            int dbBalance = defaultZero(rewardLedgerRepository.sumPointsByUserId(userId));
            balance = rewardPointsStore.hydrateBalance(userId, dbBalance);
        }

        OffsetDateTime lastUpdatedAt = rewardLedgerRepository.findFirstByUser_IdOrderByCreatedAtDesc(userId)
                .map(RewardLedgerEntity::getCreatedAt)
                .orElse(OffsetDateTime.now(ZoneOffset.UTC));

        return new RewardBalanceResponse(userId, balance, 0, lastUpdatedAt);
    }

    @Transactional(readOnly = true)
    public RewardLedgerResponse getLedger(UUID userId, int page, int size) {
        Page<RewardLedgerEntity> ledgerPage = rewardLedgerRepository.findByUser_IdOrderByCreatedAtDesc(
                userId,
                PageRequest.of(page, size));

        return new RewardLedgerResponse(
                ledgerPage.getContent().stream()
                        .map(entry -> new RewardLedgerItemResponse(
                                entry.getId(),
                                entry.getEntryType().name(),
                                entry.getPointsDelta(),
                                entry.getReferenceType().name(),
                                entry.getReferenceId(),
                                entry.getDescription(),
                                entry.getCreatedAt()))
                        .toList(),
                ledgerPage.getNumber(),
                ledgerPage.getSize(),
                ledgerPage.getTotalElements(),
                ledgerPage.getTotalPages(),
                ledgerPage.hasNext());
    }

    private int defaultZero(Integer value) {
        return value == null ? 0 : value;
    }
}
