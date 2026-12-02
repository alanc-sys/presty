package com.presty.ledger;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record LedgerEntryView(
        UUID id,
        UUID loanId,
        UUID paymentId,
        UUID installmentId,
        LedgerEntryType entryType,
        BigDecimal amount,
        BigDecimal balanceAfter,
        UUID referenceEntryId,
        String notes,
        UUID createdBy,
        Instant createdAt
) {
}
