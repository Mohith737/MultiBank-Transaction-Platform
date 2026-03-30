package com.boot41.cardplatform.service.ledger;

import com.boot41.cardplatform.entity.transaction.TransactionEntity;
import com.boot41.cardplatform.entity.transaction.TransactionStatus;
import jakarta.persistence.criteria.Predicate;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;

@Component
public class TransactionSpecificationFactory {

    public Specification<TransactionEntity> forLedger(
            UUID userId,
            OffsetDateTime fromDate,
            OffsetDateTime toDate,
            TransactionStatus status,
            List<TransactionStatus> statuses,
            BigDecimal minAmount,
            BigDecimal maxAmount,
            String currency,
            UUID cardId,
            String q) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            predicates.add(cb.equal(root.get("user").get("id"), userId));

            if (fromDate != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), fromDate));
            }
            if (toDate != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), toDate));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (statuses != null && !statuses.isEmpty()) {
                predicates.add(root.get("status").in(statuses));
            }
            if (minAmount != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("amount"), minAmount));
            }
            if (maxAmount != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("amount"), maxAmount));
            }
            if (currency != null) {
                predicates.add(cb.equal(root.get("currency"), currency));
            }
            if (cardId != null) {
                predicates.add(cb.equal(root.get("card").get("id"), cardId));
            }
            if (q != null) {
                String like = "%" + q.toLowerCase() + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("merchantName")), like),
                        cb.like(cb.lower(root.get("stripePaymentIntentId")), like)));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }
}
