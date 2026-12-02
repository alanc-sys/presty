package com.presty.creditprofile.domain.engine;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * Pure deterministic internal Presty credit scoring engine (bounded to [0, 1000]).
 *
 * <p>Scoring rules:
 * <ul>
 *     <li>Base score: {@code 500}</li>
 *     <li>On-time paid installments bonus: {@code +15} each, capped at {@code +250}</li>
 *     <li>Paid-off loans bonus: {@code +40} each, capped at {@code +250}</li>
 *     <li>Late paid installments penalty: {@code -20} each</li>
 *     <li>Active overdue penalty: {@code -35} per overdue installment plus {@code -2} per max overdue day (days penalty capped at {@code -100})</li>
 *     <li>Active lender blocks penalty: {@code -150} per blocking lender</li>
 * </ul>
 * External BCRA bureau data never alters this internal score.
 */
public class CreditScoreCalculator {

    public static final int MIN_SCORE = 0;
    public static final int MAX_SCORE = 1000;
    public static final int BASE_SCORE = 500;
    public static final int ON_TIME_INSTALLMENT_POINTS = 15;
    public static final int MAX_ON_TIME_BONUS = 250;
    public static final int PAID_OFF_LOAN_POINTS = 40;
    public static final int MAX_PAID_OFF_BONUS = 250;
    public static final int LATE_INSTALLMENT_PENALTY_POINTS = 20;
    public static final int OVERDUE_INSTALLMENT_PENALTY_POINTS = 35;
    public static final int OVERDUE_DAY_PENALTY_POINTS = 2;
    public static final int MAX_OVERDUE_DAYS_PENALTY = 100;
    public static final int ACTIVE_LENDER_BLOCK_PENALTY_POINTS = 150;

    public ScoreBreakdown calculate(CreditMetricsInput input) {
        Objects.requireNonNull(input, "CreditMetricsInput must not be null");

        int onTimeBonus = Math.min(
                Math.multiplyExact(input.onTimeInstallmentsPaid(), ON_TIME_INSTALLMENT_POINTS),
                MAX_ON_TIME_BONUS
        );
        int paidOffBonus = Math.min(
                Math.multiplyExact(input.paidOffLoans(), PAID_OFF_LOAN_POINTS),
                MAX_PAID_OFF_BONUS
        );
        int latePenalty = -Math.multiplyExact(input.lateInstallmentsPaid(), LATE_INSTALLMENT_PENALTY_POINTS);

        int overdueDaysPenalty = input.activeOverdueInstallments() > 0
                ? Math.min(Math.multiplyExact(input.maxActiveOverdueDays(), OVERDUE_DAY_PENALTY_POINTS), MAX_OVERDUE_DAYS_PENALTY)
                : 0;
        int activeOverduePenalty = -(Math.multiplyExact(input.activeOverdueInstallments(), OVERDUE_INSTALLMENT_PENALTY_POINTS)
                + overdueDaysPenalty);

        int activeBlocksPenalty = -Math.multiplyExact(input.activeLenderBlocks(), ACTIVE_LENDER_BLOCK_PENALTY_POINTS);

        int rawScore = BASE_SCORE
                + onTimeBonus
                + paidOffBonus
                + latePenalty
                + activeOverduePenalty
                + activeBlocksPenalty;

        int boundedScore = Math.max(MIN_SCORE, Math.min(MAX_SCORE, rawScore));

        BigDecimal onTimeRatio = input.totalInstallmentsPaid() == 0
                ? null
                : BigDecimal.valueOf(input.onTimeInstallmentsPaid())
                        .divide(BigDecimal.valueOf(input.totalInstallmentsPaid()), 4, RoundingMode.HALF_UP);

        return new ScoreBreakdown(
                boundedScore,
                resolveRiskBand(boundedScore),
                BASE_SCORE,
                onTimeBonus,
                paidOffBonus,
                latePenalty,
                activeOverduePenalty,
                activeBlocksPenalty,
                onTimeRatio
        );
    }

    private static String resolveRiskBand(int score) {
        if (score >= 800) {
            return "EXCELLENT";
        }
        if (score >= 650) {
            return "GOOD";
        }
        if (score >= 500) {
            return "FAIR";
        }
        if (score >= 300) {
            return "RISKY";
        }
        return "HIGH_RISK";
    }
}
