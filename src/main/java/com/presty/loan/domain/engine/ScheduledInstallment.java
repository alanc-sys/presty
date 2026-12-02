package com.presty.loan.domain.engine;

import com.presty.shared.money.MoneyUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

/**
 * Single generated installment inside an amortization schedule.
 */
public record ScheduledInstallment(
        int installmentNumber,
        LocalDate dueDate,
        BigDecimal principalDue,
        BigDecimal interestDue,
        BigDecimal remainingPrincipalAfter
) {

    public ScheduledInstallment {
        Objects.requireNonNull(dueDate, "dueDate must not be null");
        Objects.requireNonNull(principalDue, "principalDue must not be null");
        Objects.requireNonNull(interestDue, "interestDue must not be null");
        Objects.requireNonNull(remainingPrincipalAfter, "remainingPrincipalAfter must not be null");

        if (installmentNumber < 1) {
            throw new IllegalArgumentException("installmentNumber must be >= 1");
        }
        principalDue = MoneyUtils.scaleMoney(principalDue);
        interestDue = MoneyUtils.scaleMoney(interestDue);
        remainingPrincipalAfter = MoneyUtils.scaleMoney(remainingPrincipalAfter);
    }

    public BigDecimal totalDue() {
        return MoneyUtils.scaleMoney(principalDue.add(interestDue));
    }
}
