package com.boot41.cardplatform.idempotency;

public record IdempotencyReplay(int responseCode, String responseBody) {
}
