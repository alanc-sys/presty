package com.presty.shared.idempotency;

import com.presty.shared.error.ConflictException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Testcontainers
@ActiveProfiles("test")
class IdempotencyServiceIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    private IdempotencyService idempotencyService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private UUID userA;
    private UUID userB;

    @BeforeEach
    void setUpUsers() {
        userA = UUID.randomUUID();
        userB = UUID.randomUUID();

        jdbcTemplate.update(
                "INSERT INTO users (id, email, role, status, full_name) VALUES (?, ?, 'LENDER', 'VERIFIED', 'User A')",
                userA, "a-" + userA + "@presty.test"
        );
        jdbcTemplate.update(
                "INSERT INTO users (id, email, role, status, full_name) VALUES (?, ?, 'LENDER', 'VERIFIED', 'User B')",
                userB, "b-" + userB + "@presty.test"
        );
    }

    @Test
    void executesActionOnceAndReplaysStoredResponseForIdenticalRetries() {
        AtomicInteger executions = new AtomicInteger(0);
        PaymentPayload payload = new PaymentPayload(new BigDecimal("70000.00"), "TRF-123");
        String key = "idem-" + UUID.randomUUID();

        IdempotencyResult<PaymentResponse> first = idempotencyService.execute(
                key,
                userA,
                "POST /api/v1/payments/1/confirm",
                payload,
                200,
                PaymentResponse.class,
                () -> {
                    executions.incrementAndGet();
                    return new PaymentResponse("CONFIRMED", new BigDecimal("70000.00"));
                }
        );

        IdempotencyResult<PaymentResponse> retry = idempotencyService.execute(
                key,
                userA,
                "POST /api/v1/payments/1/confirm",
                payload,
                200,
                PaymentResponse.class,
                () -> {
                    executions.incrementAndGet();
                    return new PaymentResponse("SHOULD_NOT_RUN", BigDecimal.ZERO);
                }
        );

        assertThat(executions.get()).isEqualTo(1);
        assertThat(first.replayed()).isFalse();
        assertThat(first.status()).isEqualTo(200);
        assertThat(first.body().status()).isEqualTo("CONFIRMED");

        assertThat(retry.replayed()).isTrue();
        assertThat(retry.status()).isEqualTo(200);
        assertThat(retry.body()).isEqualTo(first.body());
    }

    @Test
    void rejectsKeyReuseWithDifferentPayloadAsConflict() {
        String key = "idem-conflict-" + UUID.randomUUID();

        idempotencyService.execute(
                key,
                userA,
                "POST /api/v1/loans",
                new PaymentPayload(new BigDecimal("100000.00"), "REF-1"),
                201,
                PaymentResponse.class,
                () -> new PaymentResponse("ACTIVE", new BigDecimal("100000.00"))
        );

        assertThatThrownBy(() -> idempotencyService.execute(
                key,
                userA,
                "POST /api/v1/loans",
                new PaymentPayload(new BigDecimal("250000.00"), "REF-1"),
                201,
                PaymentResponse.class,
                () -> new PaymentResponse("ACTIVE", new BigDecimal("250000.00"))
        ))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("different request payload");
    }

    @Test
    void scopesIdempotencyKeysPerUserAndEndpoint() {
        String sharedKey = "same-key-" + UUID.randomUUID();
        PaymentPayload payload = new PaymentPayload(new BigDecimal("50000.00"), "REF-X");

        IdempotencyResult<PaymentResponse> resultUserA = idempotencyService.execute(
                sharedKey,
                userA,
                "POST /api/v1/loans",
                payload,
                201,
                PaymentResponse.class,
                () -> new PaymentResponse("USER_A_LOAN", new BigDecimal("50000.00"))
        );

        IdempotencyResult<PaymentResponse> resultUserB = idempotencyService.execute(
                sharedKey,
                userB,
                "POST /api/v1/loans",
                payload,
                201,
                PaymentResponse.class,
                () -> new PaymentResponse("USER_B_LOAN", new BigDecimal("50000.00"))
        );

        assertThat(resultUserA.replayed()).isFalse();
        assertThat(resultUserB.replayed()).isFalse();
        assertThat(resultUserA.body().status()).isEqualTo("USER_A_LOAN");
        assertThat(resultUserB.body().status()).isEqualTo("USER_B_LOAN");
    }

    record PaymentPayload(BigDecimal amount, String referenceCode) {
    }

    record PaymentResponse(String status, BigDecimal amount) {
    }
}
