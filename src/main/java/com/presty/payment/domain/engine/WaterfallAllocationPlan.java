package com.presty.payment.domain.engine;

import com.presty.shared.money.MoneyUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

public record WaterfallAllocationPlan(
        BigDecimal paymentAmount,
        BigDecimal totalPayoffBefore,
        BigDecimal totalRemainingAfter,
        List<AllocationSlice> allocations
) {

    public WaterfallAllocationPlan {
        paymentAmount = MoneyUtils.scaleMoney(Objects.requireNonNull(paymentAmount));
        totalPayoffBefore = MoneyUtils.scaleMoney(Objects.requireNonNull(totalPayoffBefore));
        totalRemainingAfter = MoneyUtils.scaleMoney(Objects.requireNonNull(totalRemainingAfter));
        allocations = List.copyOf(Objects.requireNonNull(allocations));
    }
}
