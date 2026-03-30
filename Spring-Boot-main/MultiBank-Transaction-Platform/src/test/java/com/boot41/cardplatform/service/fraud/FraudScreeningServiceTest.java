package com.boot41.cardplatform.service.fraud;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.boot41.cardplatform.dto.transaction.InitiateTransactionRequest;
import com.boot41.cardplatform.dto.transaction.MerchantInfoDto;
import com.boot41.cardplatform.entity.transaction.FraudDecision;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class FraudScreeningServiceTest {

    @Test
    void evaluate_amountOverBlockThreshold_returnsBlock() {
        FraudScreeningService service = new FraudScreeningService(
                BigDecimal.valueOf(5000),
                BigDecimal.valueOf(1500),
                "4829,6051");

        var result = service.evaluate(new InitiateTransactionRequest(
                java.util.UUID.randomUUID(),
                BigDecimal.valueOf(6000),
                "USD",
                new MerchantInfoDto("ACME", "5411", "US"),
                InitiateTransactionRequest.CaptureMethod.AUTOMATIC));

        assertEquals(FraudDecision.BLOCK, result.decision());
        assertEquals("amount_over_hard_limit", result.reasonCode());
    }

    @Test
    void evaluate_watchlistMcc_returnsReview() {
        FraudScreeningService service = new FraudScreeningService(
                BigDecimal.valueOf(5000),
                BigDecimal.valueOf(1500),
                "4829,6051");

        var result = service.evaluate(new InitiateTransactionRequest(
                java.util.UUID.randomUUID(),
                BigDecimal.valueOf(200),
                "USD",
                new MerchantInfoDto("ACME", "6051", "US"),
                InitiateTransactionRequest.CaptureMethod.AUTOMATIC));

        assertEquals(FraudDecision.REVIEW, result.decision());
        assertEquals("mcc_watchlist", result.reasonCode());
    }

    @Test
    void evaluate_normalTransaction_returnsAllow() {
        FraudScreeningService service = new FraudScreeningService(
                BigDecimal.valueOf(5000),
                BigDecimal.valueOf(1500),
                "4829,6051");

        var result = service.evaluate(new InitiateTransactionRequest(
                java.util.UUID.randomUUID(),
                BigDecimal.valueOf(100),
                "USD",
                new MerchantInfoDto("ACME", "5411", "US"),
                InitiateTransactionRequest.CaptureMethod.AUTOMATIC));

        assertEquals(FraudDecision.ALLOW, result.decision());
        assertEquals("passed", result.reasonCode());
    }
}
