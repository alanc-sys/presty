package com.presty.payment;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record PaymentAllocationView(
        UUID id,
        UUID paymentId,
        UUID installmentId,
        BigDecimal lateFeeApplied,
        BigDecimal interestApplied,
        BigDecimal principalApplied,
        Instant createdAt
) {
}
