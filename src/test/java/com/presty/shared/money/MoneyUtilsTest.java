package com.presty.shared.money;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MoneyUtilsTest {

    @Test
    void scalesMoneyUsingHalfUpToTwoDecimals() {
        assertThat(MoneyUtils.scaleMoney(new BigDecimal("10.005")))
                .isEqualTo(new BigDecimal("10.01"));
        assertThat(MoneyUtils.scaleMoney(new BigDecimal("10.004")))
                .isEqualTo(new BigDecimal("10.00"));
        assertThat(MoneyUtils.scaleMoney(new BigDecimal("50000")))
                .isEqualTo(new BigDecimal("50000.00"));
    }

    @Test
    void scalesRatesToSixDecimals() {
        assertThat(MoneyUtils.scaleRate(new BigDecimal("0.1")))
                .isEqualTo(new BigDecimal("0.100000"));
        assertThat(MoneyUtils.scaleRate(new BigDecimal("0.0833335")))
                .isEqualTo(new BigDecimal("0.083334"));
    }

    @Test
    void comparesAmountsUsingNumericValueRegardlessOfScale() {
        assertThat(MoneyUtils.isZero(new BigDecimal("0"))).isTrue();
        assertThat(MoneyUtils.isZero(new BigDecimal("0.0000"))).isTrue();
        assertThat(MoneyUtils.isZero(new BigDecimal("0.01"))).isFalse();

        assertThat(MoneyUtils.isPositive(new BigDecimal("0.01"))).isTrue();
        assertThat(MoneyUtils.isPositive(new BigDecimal("0.00"))).isFalse();
        assertThat(MoneyUtils.isPositive(new BigDecimal("-0.01"))).isFalse();

        assertThat(MoneyUtils.isNegative(new BigDecimal("-0.01"))).isTrue();
        assertThat(MoneyUtils.isNegative(new BigDecimal("0.00"))).isFalse();

        assertThat(MoneyUtils.isEqual(new BigDecimal("10.5"), new BigDecimal("10.5000"))).isTrue();
    }

    @Test
    void returnsMinimumOfTwoAmounts() {
        assertThat(MoneyUtils.min(new BigDecimal("10.50"), new BigDecimal("9.99")))
                .isEqualByComparingTo("9.99");
        assertThat(MoneyUtils.min(new BigDecimal("10.5"), new BigDecimal("10.50")))
                .isEqualByComparingTo("10.50");
    }

    @Test
    void sumsCollectionAndReturnsScaledZeroWhenEmpty() {
        assertThat(MoneyUtils.sum(List.of())).isEqualTo(MoneyUtils.ZERO);

        BigDecimal total = MoneyUtils.sum(List.of(
                new BigDecimal("100.10"),
                new BigDecimal("200.205"),
                new BigDecimal("50")
        ));
        assertThat(total).isEqualTo(new BigDecimal("350.31"));
    }

    @Test
    void rejectsNullArguments() {
        assertThatThrownBy(() -> MoneyUtils.scaleMoney(null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> MoneyUtils.sum(null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> MoneyUtils.sum(Arrays.asList(new BigDecimal("10.00"), null)))
                .isInstanceOf(NullPointerException.class);
    }
}
