package com.presty.creditprofile;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Cross-lender borrower credit profile combining Presty's deterministic internal score (0–1000)
 * with an optional cached external BCRA report. Never exposes other lenders' identities.
 */
public record CreditProfileView(
        UUID userId,
        String fullName,
        int internalScore,
        String riskBand,
        int baseScore,
        int onTimeInstallmentsBonus,
        int paidOffLoansBonus,
        int lateInstallmentsPenalty,
        int activeOverduePenalty,
        int activeLenderBlocksPenalty,
        int totalLoans,
        int activeLoans,
        int paidOffLoans,
        int delinquentLoans,
        int totalInstallmentsPaid,
        int onTimeInstallmentsPaid,
        int lateInstallmentsPaid,
        BigDecimal onTimePaymentRatio,
        int activeOverdueInstallments,
        int maxActiveOverdueDays,
        int activeLenderBlocks,
        BcraReportView bcraReport,
        Instant computedAt
) {
}
