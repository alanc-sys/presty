package com.presty.payment;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record PaymentView(
        UUID id,
        UUID loanId,
        BigDecimal amount,
        PaymentMethod method,
        String referenceCode,
        String receiptFileKey,
        LocalDate paymentDate,
        PaymentStatus status,
        UUID reportedByUserId,
        UUID confirmedByUserId,
        String rejectedReason,
        UUID reversedByUserId,
        String reversalReason,
        Instant confirmedAt,
        Instant reversedAt,
        Instant createdAt,
        List<PaymentAllocationView> allocations
) {
}
