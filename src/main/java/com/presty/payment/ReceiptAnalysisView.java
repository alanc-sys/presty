package com.presty.payment;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record ReceiptAnalysisView(
        UUID id,
        UUID paymentId,
        ReceiptAnalysisStatus status,
        BigDecimal extractedAmount,
        LocalDate extractedPaymentDate,
        String extractedReferenceCode,
        String extractedDestination,
        BigDecimal confidenceScore,
        Boolean amountMatches,
        boolean duplicateReferenceFlag,
        String errorMessage,
        Instant analyzedAt,
        Instant createdAt,
        Instant updatedAt
) {
}
