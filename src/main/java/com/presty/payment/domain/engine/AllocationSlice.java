package com.presty.payment.domain.engine;

import com.presty.shared.money.MoneyUtils;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;

/**
 * Exact allocation applied to a single installment following Late Fee -> Interest -> Principal order.
 */
public record AllocationSlice(
        UUID installmentId,
        int installmentNumber,
        BigDecimal lateFeeApplied,
        BigDecimal interestApplied,
        BigDecimal principalApplied
) {

    public AllocationSlice {
        Objects.requireNonNull(installmentId, "installmentId must not be null");
        lateFeeApplied = MoneyUtils.scaleMoney(Objects.requireNonNull(lateFeeApplied));
        interestApplied = MoneyUtils.scaleMoney(Objects.requireNonNull(interestApplied));
        principalApplied = MoneyUtils.scaleMoney(Objects.requireNonNull(principalApplied));
    }

    public BigDecimal totalApplied() {
        return MoneyUtils.scaleMoney(lateFeeApplied.add(interestApplied).add(principalApplied));
    }
}
