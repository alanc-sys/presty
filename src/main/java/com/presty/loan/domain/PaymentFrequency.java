package com.presty.loan.domain;

import com.presty.shared.money.MoneyUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

/**
 * Supported installment frequencies with explicit monthly-to-period rate conversion
 * and calendar date progression (LocalDate).
 */
public enum PaymentFrequency {

    WEEKLY(4) {
        @Override
        public LocalDate dueDateForInstallment(LocalDate firstDueDate, int installmentNumber) {
            validateDueDateInputs(firstDueDate, installmentNumber);
            return firstDueDate.plusWeeks(installmentNumber - 1L);
        }
    },
    BIWEEKLY(2) {
        @Override
        public LocalDate dueDateForInstallment(LocalDate firstDueDate, int installmentNumber) {
            validateDueDateInputs(firstDueDate, installmentNumber);
            return firstDueDate.plusWeeks(2L * (installmentNumber - 1L));
        }
    },
    MONTHLY(1) {
        @Override
        public LocalDate dueDateForInstallment(LocalDate firstDueDate, int installmentNumber) {
            validateDueDateInputs(firstDueDate, installmentNumber);
            return firstDueDate.plusMonths(installmentNumber - 1L);
        }
    };

    private final int periodsPerMonth;

    PaymentFrequency(int periodsPerMonth) {
        this.periodsPerMonth = periodsPerMonth;
    }

    public int periodsPerMonth() {
        return periodsPerMonth;
    }

    /**
     * Converts a base nominal monthly rate into the effective period rate scaled to {@link MoneyUtils#RATE_SCALE}.
     */
    public BigDecimal toEffectivePeriodRate(BigDecimal monthlyRate) {
        Objects.requireNonNull(monthlyRate, "monthlyRate must not be null");
        if (MoneyUtils.isNegative(monthlyRate)) {
            throw new IllegalArgumentException("monthlyRate must not be negative");
        }
        return monthlyRate.divide(
                BigDecimal.valueOf(periodsPerMonth),
                MoneyUtils.RATE_SCALE,
                MoneyUtils.ROUNDING_MODE
        );
    }

    public abstract LocalDate dueDateForInstallment(LocalDate firstDueDate, int installmentNumber);

    private static void validateDueDateInputs(LocalDate firstDueDate, int installmentNumber) {
        Objects.requireNonNull(firstDueDate, "firstDueDate must not be null");
        if (installmentNumber < 1) {
            throw new IllegalArgumentException("installmentNumber must be >= 1");
        }
    }
}
