package com.presty.loan.domain.engine;

import com.presty.loan.domain.InterestType;
import com.presty.loan.domain.PaymentFrequency;
import com.presty.shared.money.MoneyUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

/**
 * Complete deterministic output of an amortization simulation or loan origination calculation.
 */
public record AmortizationSchedule(
        BigDecimal principalAmount,
        InterestType interestType,
        PaymentFrequency frequency,
        BigDecimal monthlyInterestRate,
        BigDecimal effectivePeriodRate,
        int installmentCount,
        BigDecimal totalInterestExpected,
        BigDecimal totalAmountExpected,
        List<ScheduledInstallment> installments
) {

    public AmortizationSchedule {
        Objects.requireNonNull(principalAmount, "principalAmount must not be null");
        Objects.requireNonNull(interestType, "interestType must not be null");
        Objects.requireNonNull(frequency, "frequency must not be null");
        Objects.requireNonNull(monthlyInterestRate, "monthlyInterestRate must not be null");
        Objects.requireNonNull(effectivePeriodRate, "effectivePeriodRate must not be null");
        Objects.requireNonNull(totalInterestExpected, "totalInterestExpected must not be null");
        Objects.requireNonNull(totalAmountExpected, "totalAmountExpected must not be null");
        Objects.requireNonNull(installments, "installments must not be null");

        principalAmount = MoneyUtils.scaleMoney(principalAmount);
        monthlyInterestRate = MoneyUtils.scaleRate(monthlyInterestRate);
        effectivePeriodRate = MoneyUtils.scaleRate(effectivePeriodRate);
        totalInterestExpected = MoneyUtils.scaleMoney(totalInterestExpected);
        totalAmountExpected = MoneyUtils.scaleMoney(totalAmountExpected);
        installments = List.copyOf(installments);
    }
}
