package com.presty.ledger;

import com.presty.shared.money.MoneyUtils;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;

/**
 * Immutable command to append an entry to ledger_entries.
 * Positive amounts increase loan balance owed; negative amounts decrease it.
 */
public record LedgerEntryCommand(
        UUID loanId,
        UUID paymentId,
        UUID installmentId,
        LedgerEntryType entryType,
        BigDecimal amount,
        UUID referenceEntryId,
        String notes,
        UUID createdBy
) {

    public LedgerEntryCommand {
        Objects.requireNonNull(loanId, "loanId must not be null");
        Objects.requireNonNull(entryType, "entryType must not be null");
        Objects.requireNonNull(amount, "amount must not be null");
        amount = MoneyUtils.scaleMoney(amount);
        if (MoneyUtils.isZero(amount)) {
            throw new IllegalArgumentException("Ledger entry amount must not be zero");
        }
    }
}
