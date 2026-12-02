package com.presty.portfolio;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Strictly read-only lender portfolio summary reconciled against the immutable financial ledger.
 */
public record PortfolioSummaryView(
        UUID lenderId,
        String currency,
        LocalDate asOfDate,
        int totalLoans,
        int pendingApprovalLoans,
        int activeLoans,
        int delinquentLoans,
        int paidOffLoans,
        int rejectedLoans,
        int cancelledLoans,
        BigDecimal totalPrincipalDeployed,
        BigDecimal totalPrincipalRecovered,
        BigDecimal totalPrincipalOutstanding,
        BigDecimal totalInterestExpected,
        BigDecimal totalInterestCollected,
        BigDecimal totalInterestOutstanding,
        BigDecimal totalLateFeesAccrued,
        BigDecimal totalLateFeesCollected,
        BigDecimal totalLateFeesWaived,
        BigDecimal totalLateFeesOutstanding,
        BigDecimal totalReceivableBalance,
        BigDecimal overdueAmount,
        int overdueInstallmentsCount
) {
}
