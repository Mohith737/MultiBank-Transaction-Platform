package com.boot41.cardplatform.service.limits;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "app.limits")
@Getter
@Setter
public class SpendingLimitProperties {

    private String defaultCurrency = "USD";
    private BigDecimal defaultPerTransaction = BigDecimal.valueOf(5000.00);
    private BigDecimal defaultDaily = BigDecimal.valueOf(12000.00);
    private BigDecimal defaultMonthly = BigDecimal.valueOf(100000.00);
    private int nearThresholdPercent = 80;
    private long reservationTtlSeconds = 1800;
    private boolean enforcementEnabled = true;
    private boolean failClosed = true;
}
