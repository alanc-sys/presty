package com.presty.shared.idempotency;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.presty.shared.error.BusinessRuleException;
import com.presty.shared.error.ConflictException;
import com.presty.shared.time.BusinessClock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Deduplicates financial write requests scoped by (idempotency_key, user_id, endpoint).
 * Replays stored responses for identical retries and rejects key reuse with a different payload (HTTP 409).
 */
@Service
public class IdempotencyService {

    public static final String HEADER_NAME = "Idempotency-Key";
    private static final int MAX_KEY_LENGTH = 128;

    private final IdempotencyRecordRepository repository;
    private final ObjectMapper objectMapper;
    private final BusinessClock clock;

    public IdempotencyService(
            IdempotencyRecordRepository repository,
            ObjectMapper objectMapper,
            BusinessClock clock
    ) {
        this.repository = repository;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Transactional
    public <T> IdempotencyResult<T> execute(
            String idempotencyKey,
            UUID userId,
            String endpoint,
            Object requestPayload,
            int successStatus,
            Class<T> responseType,
            Supplier<T> action
    ) {
        validateKey(idempotencyKey);

        String requestHash = hashPayload(requestPayload);
        IdempotencyKeyId keyId = new IdempotencyKeyId(idempotencyKey.trim(), userId, endpoint);

        Optional<IdempotencyRecord> existing = repository.findById(keyId);
        if (existing.isPresent()) {
            IdempotencyRecord record = existing.get();
            if (!record.getRequestHash().equals(requestHash)) {
                throw new ConflictException(
                        "IDEMPOTENCY_KEY_PAYLOAD_MISMATCH",
                        "Idempotency-Key was already used with a different request payload"
                );
            }
            T replayedBody = deserialize(record.getResponseBody(), responseType);
            return IdempotencyResult.replayed(record.getResponseStatus(), replayedBody);
        }

        T responseBody = action.get();
        String serializedBody = serialize(responseBody);

        IdempotencyRecord record = new IdempotencyRecord(
                keyId,
                requestHash,
                successStatus,
                serializedBody,
                clock.now()
        );
        repository.saveAndFlush(record);

        return IdempotencyResult.executed(successStatus, responseBody);
    }

    private void validateKey(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new BusinessRuleException("INVALID_IDEMPOTENCY_KEY", "Idempotency-Key header must not be blank");
        }
        if (idempotencyKey.trim().length() > MAX_KEY_LENGTH) {
            throw new BusinessRuleException(
                    "INVALID_IDEMPOTENCY_KEY",
                    "Idempotency-Key header exceeds maximum length of " + MAX_KEY_LENGTH + " characters"
            );
        }
    }

    private String hashPayload(Object payload) {
        try {
            String canonical = payload == null ? "" : objectMapper.writeValueAsString(payload);
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (JsonProcessingException | NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Failed to compute idempotency request hash", ex);
        }
    }

    private String serialize(Object body) {
        if (body == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(body);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize idempotency response body", ex);
        }
    }

    private <T> T deserialize(String json, Class<T> responseType) {
        if (json == null || responseType == Void.class) {
            return null;
        }
        try {
            return objectMapper.readValue(json, responseType);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to deserialize stored idempotency response body", ex);
        }
    }
}
