package com.boot41.cardplatform.service.fraud;

import com.boot41.cardplatform.dto.transaction.InitiateTransactionRequest;
import com.boot41.cardplatform.entity.transaction.FraudDecision;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class FraudScreeningService {

    private final BigDecimal blockAmountThreshold;
    private final BigDecimal reviewAmountThreshold;
    private final Set<String> reviewMccList;

    public FraudScreeningService(
            @Value("${app.fraud.block-amount-threshold:5000}") BigDecimal blockAmountThreshold,
            @Value("${app.fraud.review-amount-threshold:1500}") BigDecimal reviewAmountThreshold,
            @Value("${app.fraud.review-mcc-list:4829,6051}") String reviewMccCsv) {
        this.blockAmountThreshold = blockAmountThreshold;
        this.reviewAmountThreshold = reviewAmountThreshold;
        this.reviewMccList = Arrays.stream(reviewMccCsv.split(","))
                .map(String::trim)
                .filter(v -> !v.isEmpty())
                .map(v -> v.toUpperCase(Locale.ROOT))
                .collect(Collectors.toSet());
    }

    public FraudScreeningResult evaluate(InitiateTransactionRequest request) {
        BigDecimal amount = request.amount();
        String merchantMcc = request.merchant().mcc().toUpperCase(Locale.ROOT);

        if (amount.compareTo(blockAmountThreshold) > 0) {
            return new FraudScreeningResult(FraudDecision.BLOCK, "amount_over_hard_limit");
        }
        if (amount.compareTo(reviewAmountThreshold) > 0) {
            return new FraudScreeningResult(FraudDecision.REVIEW, "amount_over_review_threshold");
        }
        if (reviewMccList.contains(merchantMcc)) {
            return new FraudScreeningResult(FraudDecision.REVIEW, "mcc_watchlist");
        }

        return new FraudScreeningResult(FraudDecision.ALLOW, "passed");
    }

    public record FraudScreeningResult(
            FraudDecision decision,
            String reasonCode) {
    }
}
