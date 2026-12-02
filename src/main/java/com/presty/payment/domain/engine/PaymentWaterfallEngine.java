package com.presty.payment.domain.engine;

import com.presty.shared.money.MoneyUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Pure Java deterministic Payment Waterfall Engine (zero Spring/JPA dependencies).
 * Allocates funds strictly in chronological installment order (oldest unpaid first),
 * and within each installment: Late Fee -> Interest -> Principal.
 * Overpayments above total remaining debt are rejected with {@link OverpaymentException}.
 */
public final class PaymentWaterfallEngine {

    public WaterfallAllocationPlan allocate(BigDecimal paymentAmount, List<OpenInstallmentSnapshot> openInstallments) {
        Objects.requireNonNull(paymentAmount, "paymentAmount must not be null");
        Objects.requireNonNull(openInstallments, "openInstallments must not be null");

        BigDecimal scaledAmount = MoneyUtils.scaleMoney(paymentAmount);
        if (!MoneyUtils.isPositive(scaledAmount)) {
            throw new IllegalArgumentException("paymentAmount must be positive");
        }

        List<OpenInstallmentSnapshot> ordered = openInstallments.stream()
                .filter(inst -> MoneyUtils.isPositive(inst.totalRemaining()))
                .sorted(Comparator.comparingInt(OpenInstallmentSnapshot::installmentNumber))
                .toList();

        BigDecimal totalPayoff = MoneyUtils.sum(
                ordered.stream().map(OpenInstallmentSnapshot::totalRemaining).toList()
        );

        if (scaledAmount.compareTo(totalPayoff) > 0) {
            throw new OverpaymentException(scaledAmount, totalPayoff);
        }

        BigDecimal remaining = scaledAmount;
        List<AllocationSlice> allocations = new ArrayList<>();

        for (OpenInstallmentSnapshot inst : ordered) {
            if (MoneyUtils.isZero(remaining)) {
                break;
            }

            BigDecimal lateFeeApplied = MoneyUtils.min(remaining, inst.remainingLateFee());
            remaining = MoneyUtils.scaleMoney(remaining.subtract(lateFeeApplied));

            BigDecimal interestApplied = MoneyUtils.min(remaining, inst.remainingInterest());
            remaining = MoneyUtils.scaleMoney(remaining.subtract(interestApplied));

            BigDecimal principalApplied = MoneyUtils.min(remaining, inst.remainingPrincipal());
            remaining = MoneyUtils.scaleMoney(remaining.subtract(principalApplied));

            AllocationSlice slice = new AllocationSlice(
                    inst.installmentId(),
                    inst.installmentNumber(),
                    lateFeeApplied,
                    interestApplied,
                    principalApplied
            );
            if (MoneyUtils.isPositive(slice.totalApplied())) {
                allocations.add(slice);
            }
        }

        if (!MoneyUtils.isZero(remaining)) {
            throw new IllegalStateException("Waterfall invariant violated: unallocated remainder " + remaining);
        }

        BigDecimal allocatedTotal = MoneyUtils.sum(
                allocations.stream().map(AllocationSlice::totalApplied).toList()
        );
        if (!MoneyUtils.isEqual(allocatedTotal, scaledAmount)) {
            throw new IllegalStateException(
                    "Waterfall invariant violated: allocated " + allocatedTotal + " != payment " + scaledAmount
            );
        }

        BigDecimal remainingAfter = MoneyUtils.scaleMoney(totalPayoff.subtract(scaledAmount));
        return new WaterfallAllocationPlan(scaledAmount, totalPayoff, remainingAfter, allocations);
    }
}
