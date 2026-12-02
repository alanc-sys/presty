package com.presty.portfolio;

import com.presty.loan.InstallmentStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Upcoming or already overdue open installment for a lender's collection follow-up dashboard.
 */
public record UpcomingDueInstallmentView(
        UUID installmentId,
        UUID loanId,
        UUID borrowerUserId,
        String borrowerFullName,
        String borrowerPhone,
        int installmentNumber,
        LocalDate dueDate,
        long daysUntilDue,
        boolean overdue,
        InstallmentStatus status,
        BigDecimal remainingPrincipal,
        BigDecimal remainingInterest,
        BigDecimal remainingLateFee,
        BigDecimal totalRemaining
) {
}
