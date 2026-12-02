package com.presty.payment.domain.engine;

import com.presty.shared.money.MoneyUtils;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;

/**
 * Pure Java snapshot of remaining unpaid balances on a single installment.
 */
public record OpenInstallmentSnapshot(
        UUID installmentId,
        int installmentNumber,
        BigDecimal remainingLateFee,
        BigDecimal remainingInterest,
        BigDecimal remainingPrincipal
) {

    public OpenInstallmentSnapshot {
        Objects.requireNonNull(installmentId, "installmentId must not be null");
        Objects.requireNonNull(remainingLateFee, "remainingLateFee must not be null");
        Objects.requireNonNull(remainingInterest, "remainingInterest must not be null");
        Objects.requireNonNull(remainingPrincipal, "remainingPrincipal must not be null");

        if (installmentNumber < 1) {
            throw new IllegalArgumentException("installmentNumber must be >= 1");
        }
        remainingLateFee = MoneyUtils.scaleMoney(remainingLateFee);
        remainingInterest = MoneyUtils.scaleMoney(remainingInterest);
        remainingPrincipal = MoneyUtils.scaleMoney(remainingPrincipal);

        if (MoneyUtils.isNegative(remainingLateFee)
                || MoneyUtils.isNegative(remainingInterest)
                || MoneyUtils.isNegative(remainingPrincipal)) {
            throw new IllegalArgumentException("Remaining balances must not be negative");
        }
    }

    public BigDecimal totalRemaining() {
        return MoneyUtils.scaleMoney(remainingLateFee.add(remainingInterest).add(remainingPrincipal));
    }
}
