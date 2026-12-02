package com.presty.creditprofile.domain.engine;

import java.math.BigDecimal;

/**
 * Explainable, deterministic breakdown of a borrower's internal Presty credit score (0–1000).
 */
public record ScoreBreakdown(
        int finalScore,
        String riskBand,
        int baseScore,
        int onTimeInstallmentsBonus,
        int paidOffLoansBonus,
        int lateInstallmentsPenalty,
        int activeOverduePenalty,
        int activeLenderBlocksPenalty,
        BigDecimal onTimePaymentRatio
) {
}
