package com.presty.loan;

import com.presty.shared.money.MoneyUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record InstallmentView(
        UUID id,
        UUID loanId,
        int installmentNumber,
        LocalDate dueDate,
        BigDecimal principalDue,
        BigDecimal interestDue,
        BigDecimal lateFeeDue,
        BigDecimal principalPaid,
        BigDecimal interestPaid,
        BigDecimal lateFeePaid,
        BigDecimal lateFeeWaived,
        InstallmentStatus status,
        Instant paidAt,
        boolean paidLate
) {

    public BigDecimal remainingLateFee() {
        return MoneyUtils.scaleMoney(lateFeeDue.subtract(lateFeePaid).subtract(lateFeeWaived));
    }

    public BigDecimal remainingInterest() {
        return MoneyUtils.scaleMoney(interestDue.subtract(interestPaid));
    }

    public BigDecimal remainingPrincipal() {
        return MoneyUtils.scaleMoney(principalDue.subtract(principalPaid));
    }

    public BigDecimal totalRemaining() {
        return MoneyUtils.scaleMoney(remainingLateFee().add(remainingInterest()).add(remainingPrincipal()));
    }

    public BigDecimal overdueBaseAmount() {
        return MoneyUtils.scaleMoney(remainingPrincipal().add(remainingInterest()));
    }
}
