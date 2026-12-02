package com.presty.creditprofile.domain.engine;

/**
 * Aggregated cross-lender credit performance metrics for a borrower.
 * Pure domain input consumed by {@link CreditScoreCalculator}.
 */
public record CreditMetricsInput(
        int totalLoans,
        int activeLoans,
        int paidOffLoans,
        int delinquentLoans,
        int totalInstallmentsPaid,
        int onTimeInstallmentsPaid,
        int lateInstallmentsPaid,
        int activeOverdueInstallments,
        int maxActiveOverdueDays,
        int activeLenderBlocks
) {

    public CreditMetricsInput {
        requireNonNegative(totalLoans, "totalLoans");
        requireNonNegative(activeLoans, "activeLoans");
        requireNonNegative(paidOffLoans, "paidOffLoans");
        requireNonNegative(delinquentLoans, "delinquentLoans");
        requireNonNegative(totalInstallmentsPaid, "totalInstallmentsPaid");
        requireNonNegative(onTimeInstallmentsPaid, "onTimeInstallmentsPaid");
        requireNonNegative(lateInstallmentsPaid, "lateInstallmentsPaid");
        requireNonNegative(activeOverdueInstallments, "activeOverdueInstallments");
        requireNonNegative(maxActiveOverdueDays, "maxActiveOverdueDays");
        requireNonNegative(activeLenderBlocks, "activeLenderBlocks");
        if (onTimeInstallmentsPaid + lateInstallmentsPaid > totalInstallmentsPaid) {
            throw new IllegalArgumentException(
                    "onTimeInstallmentsPaid + lateInstallmentsPaid cannot exceed totalInstallmentsPaid"
            );
        }
    }

    private static void requireNonNegative(int value, String field) {
        if (value < 0) {
            throw new IllegalArgumentException(field + " must be >= 0");
        }
    }
}
