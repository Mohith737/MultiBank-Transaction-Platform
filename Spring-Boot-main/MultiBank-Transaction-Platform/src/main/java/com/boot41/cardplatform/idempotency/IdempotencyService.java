package com.boot41.cardplatform.idempotency;

import com.boot41.cardplatform.exception.IdempotencyConflictException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class IdempotencyService {

    private final IdempotencyRecordRepository repository;

    @Transactional
    public Optional<IdempotencyReplay> begin(String scope, String key, String requestPayload) {
        String hash = hash(requestPayload);
        Optional<IdempotencyRecord> existing = repository.findByScopeAndIdempotencyKey(scope, key);

        if (existing.isPresent()) {
            IdempotencyRecord record = existing.get();
            if (!record.getRequestHash().equals(hash)) {
                throw new IdempotencyConflictException("Idempotency key reused with a different request payload");
            }
            if (record.getResponseCode() != null && record.getResponseBody() != null) {
                return Optional.of(new IdempotencyReplay(record.getResponseCode(), record.getResponseBody()));
            }
            return Optional.empty();
        }

        IdempotencyRecord record = new IdempotencyRecord();
        record.setScope(scope);
        record.setIdempotencyKey(key);
        record.setRequestHash(hash);
        repository.save(record);
        return Optional.empty();
    }

    @Transactional
    public void complete(String scope, String key, int responseCode, String responseBody) {
        IdempotencyRecord record = repository.findByScopeAndIdempotencyKey(scope, key)
                .orElseThrow(() -> new IdempotencyConflictException("Idempotency record not found for completion"));

        record.setResponseCode(responseCode);
        record.setResponseBody(responseBody);
        repository.save(record);
    }

    public String hash(String payload) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to hash payload", ex);
        }
    }
}
