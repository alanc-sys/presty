package com.presty.shared.money;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.Objects;

/**
 * Pure monetary arithmetic helpers for Presty (ARS).
 * Enforces exact BigDecimal scaling and compareTo semantics (never BigDecimal.equals).
 */
public final class MoneyUtils {

    public static final int MONEY_SCALE = 2;
    public static final int RATE_SCALE = 6;
    public static final RoundingMode ROUNDING_MODE = RoundingMode.HALF_UP;
    public static final BigDecimal ZERO = BigDecimal.ZERO.setScale(MONEY_SCALE, ROUNDING_MODE);

    private MoneyUtils() {
    }

    public static BigDecimal scaleMoney(BigDecimal value) {
        Objects.requireNonNull(value, "Monetary amount must not be null");
        return value.setScale(MONEY_SCALE, ROUNDING_MODE);
    }

    public static BigDecimal scaleRate(BigDecimal rate) {
        Objects.requireNonNull(rate, "Rate must not be null");
        return rate.setScale(RATE_SCALE, ROUNDING_MODE);
    }

    public static boolean isPositive(BigDecimal value) {
        Objects.requireNonNull(value, "Monetary amount must not be null");
        return value.compareTo(BigDecimal.ZERO) > 0;
    }

    public static boolean isNegative(BigDecimal value) {
        Objects.requireNonNull(value, "Monetary amount must not be null");
        return value.compareTo(BigDecimal.ZERO) < 0;
    }

    public static boolean isZero(BigDecimal value) {
        Objects.requireNonNull(value, "Monetary amount must not be null");
        return value.compareTo(BigDecimal.ZERO) == 0;
    }

    public static boolean isEqual(BigDecimal a, BigDecimal b) {
        Objects.requireNonNull(a, "First amount must not be null");
        Objects.requireNonNull(b, "Second amount must not be null");
        return a.compareTo(b) == 0;
    }

    public static BigDecimal min(BigDecimal a, BigDecimal b) {
        Objects.requireNonNull(a, "First amount must not be null");
        Objects.requireNonNull(b, "Second amount must not be null");
        return a.compareTo(b) <= 0 ? a : b;
    }

    public static BigDecimal sum(Collection<BigDecimal> values) {
        Objects.requireNonNull(values, "Values collection must not be null");
        BigDecimal total = BigDecimal.ZERO;
        for (BigDecimal value : values) {
            Objects.requireNonNull(value, "Monetary collection must not contain null elements");
            total = total.add(value);
        }
        return scaleMoney(total);
    }
}
