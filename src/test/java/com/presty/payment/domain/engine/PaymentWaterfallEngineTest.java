package com.presty.payment.domain.engine;

import com.presty.shared.money.MoneyUtils;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PaymentWaterfallEngineTest {

    private final PaymentWaterfallEngine engine = new PaymentWaterfallEngine();

    @Test
    void allocatesStrictlyLateFeeThenInterestThenPrincipalAcrossInstallments() {
        UUID inst1Id = UUID.randomUUID();
        UUID inst2Id = UUID.randomUUID();

        // Pass out of order to verify chronological sorting by installmentNumber
        List<OpenInstallmentSnapshot> open = List.of(
                new OpenInstallmentSnapshot(inst2Id, 2, MoneyUtils.ZERO, new BigDecimal("10000.00"), new BigDecimal("50000.00")),
                new OpenInstallmentSnapshot(inst1Id, 1, new BigDecimal("2000.00"), new BigDecimal("10000.00"), new BigDecimal("50000.00"))
        );

        WaterfallAllocationPlan plan = engine.allocate(new BigDecimal("70000.00"), open);

        assertThat(plan.totalPayoffBefore()).isEqualTo(new BigDecimal("122000.00"));
        assertThat(plan.totalRemainingAfter()).isEqualTo(new BigDecimal("52000.00"));
        assertThat(plan.allocations()).hasSize(2);

        AllocationSlice first = plan.allocations().get(0);
        assertThat(first.installmentId()).isEqualTo(inst1Id);
        assertThat(first.lateFeeApplied()).isEqualTo(new BigDecimal("2000.00"));
        assertThat(first.interestApplied()).isEqualTo(new BigDecimal("10000.00"));
        assertThat(first.principalApplied()).isEqualTo(new BigDecimal("50000.00"));

        AllocationSlice second = plan.allocations().get(1);
        assertThat(second.installmentId()).isEqualTo(inst2Id);
        assertThat(second.lateFeeApplied()).isEqualTo(MoneyUtils.ZERO);
        assertThat(second.interestApplied()).isEqualTo(new BigDecimal("8000.00"));
        assertThat(second.principalApplied()).isEqualTo(MoneyUtils.ZERO);
    }

    @Test
    void allocatesPartialPaymentCoveringOnlyLateFee() {
        UUID inst1Id = UUID.randomUUID();
        List<OpenInstallmentSnapshot> open = List.of(
                new OpenInstallmentSnapshot(inst1Id, 1, new BigDecimal("2500.00"), new BigDecimal("10000.00"), new BigDecimal("50000.00"))
        );

        WaterfallAllocationPlan plan = engine.allocate(new BigDecimal("1500.00"), open);

        assertThat(plan.allocations()).hasSize(1);
        assertThat(plan.allocations().get(0).lateFeeApplied()).isEqualTo(new BigDecimal("1500.00"));
        assertThat(plan.allocations().get(0).interestApplied()).isEqualTo(MoneyUtils.ZERO);
        assertThat(plan.allocations().get(0).principalApplied()).isEqualTo(MoneyUtils.ZERO);
        assertThat(plan.totalRemainingAfter()).isEqualTo(new BigDecimal("61000.00"));
    }

    @Test
    void settlesExactFullPayoffBalanceToZero() {
        UUID inst1Id = UUID.randomUUID();
        List<OpenInstallmentSnapshot> open = List.of(
                new OpenInstallmentSnapshot(inst1Id, 1, new BigDecimal("500.00"), new BigDecimal("5000.00"), new BigDecimal("25000.00"))
        );

        WaterfallAllocationPlan plan = engine.allocate(new BigDecimal("30500.00"), open);

        assertThat(plan.totalRemainingAfter()).isEqualTo(MoneyUtils.ZERO);
        assertThat(plan.allocations().get(0).totalApplied()).isEqualTo(new BigDecimal("30500.00"));
    }

    @Test
    void rejectsOverpaymentReportingExactPayoffBalance() {
        UUID inst1Id = UUID.randomUUID();
        List<OpenInstallmentSnapshot> open = List.of(
                new OpenInstallmentSnapshot(inst1Id, 1, new BigDecimal("2000.00"), new BigDecimal("10000.00"), new BigDecimal("50000.00"))
        );

        assertThatThrownBy(() -> engine.allocate(new BigDecimal("62000.01"), open))
                .isInstanceOf(OverpaymentException.class)
                .satisfies(ex -> {
                    OverpaymentException over = (OverpaymentException) ex;
                    assertThat(over.getExactPayoffBalance()).isEqualTo(new BigDecimal("62000.00"));
                    assertThat(over.getRequestedAmount()).isEqualTo(new BigDecimal("62000.01"));
                });
    }
}
