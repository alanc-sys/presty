package com.presty.loan;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record LoanSimulationView(
        UUID lenderId,
        String currency,
        BigDecimal principalAmount,
        String interestType,
        BigDecimal monthlyInterestRate,
        BigDecimal effectivePeriodRate,
        String frequency,
        int installmentCount,
        int graceDays,
        BigDecimal dailyLateFeeRate,
        LocalDate firstDueDate,
        BigDecimal totalInterestExpected,
        BigDecimal totalAmountExpected,
        List<SimulatedInstallment> installments
) {

    public record SimulatedInstallment(
            int installmentNumber,
            LocalDate dueDate,
            BigDecimal principalDue,
            BigDecimal interestDue,
            BigDecimal totalDue,
            BigDecimal remainingPrincipalAfter
    ) {
    }
}
