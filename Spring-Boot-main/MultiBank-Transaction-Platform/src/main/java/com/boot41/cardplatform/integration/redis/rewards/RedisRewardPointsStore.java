package com.boot41.cardplatform.integration.redis.rewards;

import java.util.List;
import java.util.UUID;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

@Component
public class RedisRewardPointsStore implements RewardPointsStore {

    private final StringRedisTemplate redisTemplate;
    private final DefaultRedisScript<List> earnScript;
    private final DefaultRedisScript<List> redeemScript;
    private final DefaultRedisScript<Long> rollbackScript;

    public RedisRewardPointsStore(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;

        this.earnScript = new DefaultRedisScript<>();
        this.earnScript.setLocation(new ClassPathResource("redis/rewards/earn_points_atomic.lua"));
        this.earnScript.setResultType(List.class);

        this.redeemScript = new DefaultRedisScript<>();
        this.redeemScript.setLocation(new ClassPathResource("redis/rewards/redeem_points_atomic.lua"));
        this.redeemScript.setResultType(List.class);

        this.rollbackScript = new DefaultRedisScript<>();
        this.rollbackScript.setLocation(new ClassPathResource("redis/rewards/rollback_redeem_points.lua"));
        this.rollbackScript.setResultType(Long.class);
    }

    @Override
    public int currentBalance(UUID userId) {
        String raw = redisTemplate.opsForValue().get(balanceKey(userId));
        if (raw == null || raw.isBlank()) {
            return 0;
        }
        return Integer.parseInt(raw);
    }

    @Override
    public int hydrateBalance(UUID userId, int balance) {
        redisTemplate.opsForValue().set(balanceKey(userId), String.valueOf(Math.max(balance, 0)));
        return Math.max(balance, 0);
    }

    @Override
    public EarnResult earnIfAbsent(UUID userId, String stripeEventId, int points, long markerTtlSeconds) {
        List result = redisTemplate.execute(
                earnScript,
                List.of(balanceKey(userId), earnMarkerKey(stripeEventId)),
                String.valueOf(points),
                String.valueOf(markerTtlSeconds));

        if (result == null || result.size() < 2) {
            throw new IllegalStateException("Unexpected Redis earn script response");
        }

        long code = toLong(result.get(0));
        int balanceAfter = Math.toIntExact(toLong(result.get(1)));
        return new EarnResult(code == 1L, balanceAfter);
    }

    @Override
    public RedemptionResult redeem(UUID userId, String idempotencyKey, int points, long markerTtlSeconds) {
        List result = redisTemplate.execute(
                redeemScript,
                List.of(balanceKey(userId), redemptionMarkerKey(userId, idempotencyKey)),
                String.valueOf(points),
                String.valueOf(markerTtlSeconds));

        if (result == null || result.size() < 2) {
            throw new IllegalStateException("Unexpected Redis redeem script response");
        }

        long code = toLong(result.get(0));
        int balanceAfter = Math.toIntExact(toLong(result.get(1)));

        if (code == 1L) {
            return new RedemptionResult(Status.APPLIED, balanceAfter);
        }
        if (code == 2L) {
            return new RedemptionResult(Status.ALREADY_APPLIED, balanceAfter);
        }
        if (code == -1L) {
            return new RedemptionResult(Status.INSUFFICIENT, balanceAfter);
        }
        throw new IllegalStateException("Unexpected redeem response code: " + code);
    }

    @Override
    public int rollbackRedemption(UUID userId, String idempotencyKey, int points, long markerTtlSeconds) {
        Long value = redisTemplate.execute(
                rollbackScript,
                List.of(balanceKey(userId), redemptionMarkerKey(userId, idempotencyKey)),
                String.valueOf(points),
                String.valueOf(markerTtlSeconds));
        if (value == null) {
            throw new IllegalStateException("Unexpected Redis rollback response");
        }
        return Math.toIntExact(value);
    }

    private String balanceKey(UUID userId) {
        return "reward:balance:" + userId;
    }

    private String earnMarkerKey(String stripeEventId) {
        return "reward:earn:event:" + stripeEventId;
    }

    private String redemptionMarkerKey(UUID userId, String idempotencyKey) {
        return "reward:redeem:" + userId + ":" + idempotencyKey;
    }

    private long toLong(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        return Long.parseLong(String.valueOf(value));
    }
}
