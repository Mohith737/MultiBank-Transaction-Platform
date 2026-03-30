package com.boot41.cardplatform.service.rewards;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class RewardsProperties {

    private final long redemptionMarkerTtlSeconds;
    private final long earnMarkerTtlSeconds;
    private final boolean failClosed;

    public RewardsProperties(
            @Value("${app.rewards.redis.redemption-marker-ttl-seconds:1800}") long redemptionMarkerTtlSeconds,
            @Value("${app.rewards.redis.earn-marker-ttl-seconds:604800}") long earnMarkerTtlSeconds,
            @Value("${app.rewards.fail-closed:true}") boolean failClosed) {
        this.redemptionMarkerTtlSeconds = redemptionMarkerTtlSeconds;
        this.earnMarkerTtlSeconds = earnMarkerTtlSeconds;
        this.failClosed = failClosed;
    }

    public long getRedemptionMarkerTtlSeconds() {
        return redemptionMarkerTtlSeconds;
    }

    public long getEarnMarkerTtlSeconds() {
        return earnMarkerTtlSeconds;
    }

    public boolean isFailClosed() {
        return failClosed;
    }
}
