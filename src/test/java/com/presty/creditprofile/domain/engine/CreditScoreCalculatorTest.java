package com.presty.creditprofile.domain.engine;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CreditScoreCalculatorTest {

    private final CreditScoreCalculator calculator = new CreditScoreCalculator();

    @Test
    void brandNewBorrowerStartsAtBaseScore500WithNullOnTimeRatio() {
        CreditMetricsInput input = new CreditMetricsInput(0, 0, 0, 0, 0, 0, 0, 0, 0, 0);

        ScoreBreakdown breakdown = calculator.calculate(input);

        assertThat(breakdown.finalScore()).isEqualTo(500);
        assertThat(breakdown.riskBand()).isEqualTo("FAIR");
        assertThat(breakdown.baseScore()).isEqualTo(500);
        assertThat(breakdown.onTimeInstallmentsBonus()).isZero();
        assertThat(breakdown.paidOffLoansBonus()).isZero();
        assertThat(breakdown.lateInstallmentsPenalty()).isZero();
        assertThat(breakdown.activeOverduePenalty()).isZero();
        assertThat(breakdown.activeLenderBlocksPenalty()).isZero();
        assertThat(breakdown.onTimePaymentRatio()).isNull();
    }

    @Test
    void bonusesAreCappedAndScoreNeverExceeds1000() {
        CreditMetricsInput input = new CreditMetricsInput(
                10, 0, 10, 0,
                30, 30, 0,
                0, 0, 0
        );

        ScoreBreakdown breakdown = calculator.calculate(input);

        assertThat(breakdown.onTimeInstallmentsBonus()).isEqualTo(250);
        assertThat(breakdown.paidOffLoansBonus()).isEqualTo(250);
        assertThat(breakdown.finalScore()).isEqualTo(1000);
        assertThat(breakdown.riskBand()).isEqualTo("EXCELLENT");
        assertThat(breakdown.onTimePaymentRatio()).isEqualByComparingTo(new BigDecimal("1.0000"));
    }

    @Test
    void calculatesExactMixOfBonusesAndPenalties() {
        // 500 + (4*15=60) + (1*40=40) - (1*20=20) - (2*35 + 10*2=90) - (1*150=150) = 340 (RISKY)
        CreditMetricsInput input = new CreditMetricsInput(
                2, 1, 1, 1,
                5, 4, 1,
                2, 10, 1
        );

        ScoreBreakdown breakdown = calculator.calculate(input);

        assertThat(breakdown.onTimeInstallmentsBonus()).isEqualTo(60);
        assertThat(breakdown.paidOffLoansBonus()).isEqualTo(40);
        assertThat(breakdown.lateInstallmentsPenalty()).isEqualTo(-20);
        assertThat(breakdown.activeOverduePenalty()).isEqualTo(-90);
        assertThat(breakdown.activeLenderBlocksPenalty()).isEqualTo(-150);
        assertThat(breakdown.finalScore()).isEqualTo(340);
        assertThat(breakdown.riskBand()).isEqualTo("RISKY");
        assertThat(breakdown.onTimePaymentRatio()).isEqualByComparingTo(new BigDecimal("0.8000"));
    }

    @Test
    void overdueDaysPenaltyIsCappedAt100AndScoreNeverDropsBelowZero() {
        CreditMetricsInput input = new CreditMetricsInput(
                4, 4, 0, 4,
                0, 0, 0,
                5, 180, 4
        );

        ScoreBreakdown breakdown = calculator.calculate(input);

        // 5*35 + min(180*2, 100) = 175 + 100 = 275
        assertThat(breakdown.activeOverduePenalty()).isEqualTo(-275);
        assertThat(breakdown.activeLenderBlocksPenalty()).isEqualTo(-600);
        assertThat(breakdown.finalScore()).isEqualTo(0);
        assertThat(breakdown.riskBand()).isEqualTo("HIGH_RISK");
    }

    @Test
    void rejectsInvalidMetricInputs() {
        assertThatThrownBy(() -> new CreditMetricsInput(-1, 0, 0, 0, 0, 0, 0, 0, 0, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CreditMetricsInput(1, 0, 0, 0, 2, 2, 1, 0, 0, 0))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
