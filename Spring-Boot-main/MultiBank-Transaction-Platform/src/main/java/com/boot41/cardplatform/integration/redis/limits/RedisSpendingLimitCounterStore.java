package com.boot41.cardplatform.integration.redis.limits;

import com.boot41.cardplatform.service.limits.SpendingLimitPolicy;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

@Component
public class RedisSpendingLimitCounterStore implements SpendingLimitCounterStore {

    private final StringRedisTemplate redisTemplate;
    private final DefaultRedisScript<List> reserveScript;
    private final DefaultRedisScript<Long> releaseScript;

    public RedisSpendingLimitCounterStore(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
        this.reserveScript = new DefaultRedisScript<>();
        this.reserveScript.setLocation(new ClassPathResource("redis/limits/reserve_spending_limit.lua"));
        this.reserveScript.setResultType(List.class);

        this.releaseScript = new DefaultRedisScript<>();
        this.releaseScript.setLocation(new ClassPathResource("redis/limits/release_spending_limit.lua"));
        this.releaseScript.setResultType(Long.class);
    }

    @Override
    public ReserveResult reserve(
            UUID userId,
            String currency,
            BigDecimal amount,
            SpendingLimitPolicy policy,
            String reservationId,
            long reservationTtlSeconds) {
        String normalizedCurrency = normalizeCurrency(currency);
        String dailyKey = dailyKey(userId, normalizedCurrency);
        String monthlyKey = monthlyKey(userId, normalizedCurrency);
        String reservationKey = reservationKey(userId, reservationId);

        long amountMinor = toMinorUnits(amount);
        long perTxLimitMinor = toMinorUnits(policy.perTransactionLimit());
        long dailyLimitMinor = toMinorUnits(policy.dailyLimit());
        long monthlyLimitMinor = toMinorUnits(policy.monthlyLimit());

        List result = redisTemplate.execute(
                reserveScript,
                List.of(dailyKey, monthlyKey, reservationKey),
                String.valueOf(amountMinor),
                String.valueOf(perTxLimitMinor),
                String.valueOf(dailyLimitMinor),
                String.valueOf(monthlyLimitMinor),
                String.valueOf(secondsUntilEndOfUtcDay()),
                String.valueOf(secondsUntilEndOfUtcMonth()),
                String.valueOf(reservationTtlSeconds));

        if (result == null || result.size() < 3) {
            throw new IllegalStateException("Unexpected Redis reserve script response");
        }

        long code = toLong(result.get(0));
        BigDecimal dailyUsed = fromMinorUnits(toLong(result.get(1)));
        BigDecimal monthlyUsed = fromMinorUnits(toLong(result.get(2)));

        return new ReserveResult(mapStatus(code), dailyUsed, monthlyUsed);
    }

    @Override
    public void release(UUID userId, String reservationId) {
        redisTemplate.execute(releaseScript, List.of(reservationKey(userId, reservationId)));
    }

    @Override
    public UsageSnapshot usage(UUID userId, String currency) {
        String normalizedCurrency = normalizeCurrency(currency);
        BigDecimal daily = fromMinorUnits(readCounter(dailyKey(userId, normalizedCurrency)));
        BigDecimal monthly = fromMinorUnits(readCounter(monthlyKey(userId, normalizedCurrency)));
        return new UsageSnapshot(daily, monthly);
    }

    private long readCounter(String key) {
        String raw = redisTemplate.opsForValue().get(key);
        if (raw == null || raw.isBlank()) {
            return 0L;
        }
        return Long.parseLong(raw);
    }

    private Status mapStatus(long code) {
        if (code == 1L) {
            return Status.ALLOWED;
        }
        if (code == 2L) {
            return Status.ALREADY_RESERVED;
        }
        if (code == -1L) {
            return Status.PER_TRANSACTION_BREACH;
        }
        if (code == -2L) {
            return Status.DAILY_BREACH;
        }
        if (code == -3L) {
            return Status.MONTHLY_BREACH;
        }
        throw new IllegalStateException("Unexpected reserve response code: " + code);
    }

    private String dailyKey(UUID userId, String currency) {
        return "limit:daily:" + userId + ":" + currency + ":" + LocalDate.now(ZoneOffset.UTC);
    }

    private String monthlyKey(UUID userId, String currency) {
        return "limit:monthly:" + userId + ":" + currency + ":" + YearMonth.now(ZoneOffset.UTC);
    }

    private String reservationKey(UUID userId, String reservationId) {
        return "limit:reservation:" + userId + ":" + reservationId;
    }

    private String normalizeCurrency(String currency) {
        return currency.toUpperCase(Locale.ROOT);
    }

    private long secondsUntilEndOfUtcDay() {
        ZonedDateTime now = ZonedDateTime.now(ZoneOffset.UTC);
        ZonedDateTime nextDay = now.toLocalDate().plusDays(1).atStartOfDay(ZoneOffset.UTC);
        return Math.max(1L, nextDay.toEpochSecond() - now.toEpochSecond());
    }

    private long secondsUntilEndOfUtcMonth() {
        ZonedDateTime now = ZonedDateTime.now(ZoneOffset.UTC);
        YearMonth nextMonth = YearMonth.from(now).plusMonths(1);
        ZonedDateTime monthStart = nextMonth.atDay(1).atStartOfDay(ZoneOffset.UTC);
        return Math.max(1L, monthStart.toEpochSecond() - now.toEpochSecond());
    }

    private long toMinorUnits(BigDecimal value) {
        return value.movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact();
    }

    private BigDecimal fromMinorUnits(long value) {
        return BigDecimal.valueOf(value, 2);
    }

    private long toLong(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        return Long.parseLong(String.valueOf(value));
    }
}
