package com.presty.loan;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record LoanView(
        UUID id,
        UUID lenderId,
        UUID borrowerUserId,
        UUID loanProductId,
        String currency,
        BigDecimal principalAmount,
        String interestType,
        BigDecimal monthlyInterestRate,
        BigDecimal effectivePeriodRate,
        String frequency,
        int installmentCount,
        int graceDays,
        BigDecimal dailyLateFeeRate,
        BigDecimal totalInterestExpected,
        BigDecimal totalAmountExpected,
        LocalDate firstDueDate,
        Instant disbursedAt,
        LoanStatus status,
        String rejectionReason,
        UUID requestedBy,
        UUID approvedBy,
        Instant createdAt,
        Instant updatedAt
) {

    public boolean isOpenForPayments() {
        return status == LoanStatus.ACTIVE || status == LoanStatus.DELINQUENT;
    }
}
