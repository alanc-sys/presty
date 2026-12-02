package com.presty.loan.domain.engine;

import com.presty.loan.domain.InterestType;
import com.presty.loan.domain.PaymentFrequency;
import com.presty.shared.money.MoneyUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

/**
 * Immutable input parameters for pure amortization schedule generation.
 */
public record ScheduleRequest(
        BigDecimal principalAmount,
        InterestType interestType,
        BigDecimal monthlyInterestRate,
        PaymentFrequency frequency,
        int installmentCount,
        LocalDate firstDueDate
) {

    public ScheduleRequest {
        Objects.requireNonNull(principalAmount, "principalAmount must not be null");
        Objects.requireNonNull(interestType, "interestType must not be null");
        Objects.requireNonNull(monthlyInterestRate, "monthlyInterestRate must not be null");
        Objects.requireNonNull(frequency, "frequency must not be null");
        Objects.requireNonNull(firstDueDate, "firstDueDate must not be null");

        principalAmount = MoneyUtils.scaleMoney(principalAmount);
        monthlyInterestRate = MoneyUtils.scaleRate(monthlyInterestRate);

        if (!MoneyUtils.isPositive(principalAmount)) {
            throw new IllegalArgumentException("principalAmount must be positive");
        }
        if (MoneyUtils.isNegative(monthlyInterestRate)) {
            throw new IllegalArgumentException("monthlyInterestRate must not be negative");
        }
        if (installmentCount < 1) {
            throw new IllegalArgumentException("installmentCount must be >= 1");
        }
    }
}
