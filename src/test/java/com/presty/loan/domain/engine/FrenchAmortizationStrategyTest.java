package com.presty.loan.domain.engine;

import com.presty.loan.domain.InterestType;
import com.presty.loan.domain.PaymentFrequency;
import com.presty.shared.money.MoneyUtils;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class FrenchAmortizationStrategyTest {

    private final LoanScheduleCalculator calculator = new LoanScheduleCalculator();

    @Test
    void calculatesStandardFrenchAmortizationWithDecreasingInterestAndZeroEndingBalance() {
        // P = 100,000 ARS, r = 10% monthly, n = 3 => PMT = 40,211.48
        ScheduleRequest request = new ScheduleRequest(
                new BigDecimal("100000.00"),
                InterestType.FRENCH_AMORTIZATION,
                new BigDecimal("0.10"),
                PaymentFrequency.MONTHLY,
                3,
                LocalDate.of(2026, 12, 15)
        );

        AmortizationSchedule schedule = calculator.calculate(request);

        assertThat(schedule.installments()).hasSize(3);

        ScheduledInstallment inst1 = schedule.installments().get(0);
        ScheduledInstallment inst2 = schedule.installments().get(1);
        ScheduledInstallment inst3 = schedule.installments().get(2);

        // Installment 1: interest = 10,000.00, principal = 30,211.48, remaining = 69,788.52
        assertThat(inst1.interestDue()).isEqualTo(new BigDecimal("10000.00"));
        assertThat(inst1.principalDue()).isEqualTo(new BigDecimal("30211.48"));
        assertThat(inst1.totalDue()).isEqualTo(new BigDecimal("40211.48"));
        assertThat(inst1.remainingPrincipalAfter()).isEqualTo(new BigDecimal("69788.52"));

        // Installment 2: interest = 6,978.85, principal = 33,232.63, remaining = 36,555.89
        assertThat(inst2.interestDue()).isEqualTo(new BigDecimal("6978.85"));
        assertThat(inst2.principalDue()).isEqualTo(new BigDecimal("33232.63"));
        assertThat(inst2.totalDue()).isEqualTo(new BigDecimal("40211.48"));
        assertThat(inst2.remainingPrincipalAfter()).isEqualTo(new BigDecimal("36555.89"));

        // Installment 3 absorbs final residual: interest = 3,655.59, principal = 36,555.89, remaining = 0.00
        assertThat(inst3.interestDue()).isEqualTo(new BigDecimal("3655.59"));
        assertThat(inst3.principalDue()).isEqualTo(new BigDecimal("36555.89"));
        assertThat(inst3.remainingPrincipalAfter()).isEqualTo(MoneyUtils.ZERO);

        // Interest decreases and principal increases across installments
        assertThat(inst1.interestDue()).isGreaterThan(inst2.interestDue());
        assertThat(inst2.interestDue()).isGreaterThan(inst3.interestDue());
        assertThat(inst1.principalDue()).isLessThan(inst2.principalDue());
        assertThat(inst2.principalDue()).isLessThan(inst3.principalDue());

        BigDecimal principalSum = MoneyUtils.sum(
                schedule.installments().stream().map(ScheduledInstallment::principalDue).toList()
        );
        assertThat(principalSum).isEqualTo(new BigDecimal("100000.00"));
        assertThat(schedule.totalInterestExpected()).isEqualTo(new BigDecimal("20634.44"));
        assertThat(schedule.totalAmountExpected()).isEqualTo(new BigDecimal("120634.44"));
    }

    @Test
    void handlesZeroInterestWithoutDivisionByZero() {
        ScheduleRequest request = new ScheduleRequest(
                new BigDecimal("100000.00"),
                InterestType.FRENCH_AMORTIZATION,
                BigDecimal.ZERO,
                PaymentFrequency.MONTHLY,
                3,
                LocalDate.of(2026, 12, 1)
        );

        AmortizationSchedule schedule = calculator.calculate(request);

        assertThat(schedule.totalInterestExpected()).isEqualTo(MoneyUtils.ZERO);
        assertThat(schedule.totalAmountExpected()).isEqualTo(new BigDecimal("100000.00"));
        assertThat(schedule.installments().get(0).principalDue()).isEqualTo(new BigDecimal("33333.33"));
        assertThat(schedule.installments().get(1).principalDue()).isEqualTo(new BigDecimal("33333.33"));
        assertThat(schedule.installments().get(2).principalDue()).isEqualTo(new BigDecimal("33333.34"));
        assertThat(schedule.installments().get(2).remainingPrincipalAfter()).isEqualTo(MoneyUtils.ZERO);
    }

    @Test
    void handlesSingleInstallmentLoan() {
        ScheduleRequest request = new ScheduleRequest(
                new BigDecimal("50000.00"),
                InterestType.FRENCH_AMORTIZATION,
                new BigDecimal("0.08"),
                PaymentFrequency.MONTHLY,
                1,
                LocalDate.of(2026, 12, 20)
        );

        AmortizationSchedule schedule = calculator.calculate(request);

        assertThat(schedule.installments()).hasSize(1);
        assertThat(schedule.installments().get(0).principalDue()).isEqualTo(new BigDecimal("50000.00"));
        assertThat(schedule.installments().get(0).interestDue()).isEqualTo(new BigDecimal("4000.00"));
        assertThat(schedule.installments().get(0).remainingPrincipalAfter()).isEqualTo(MoneyUtils.ZERO);
    }

    @Test
    void frenchTotalInterestIsLowerThanFlatSimpleForSameTerms() {
        ScheduleRequest flat = new ScheduleRequest(
                new BigDecimal("200000.00"),
                InterestType.FLAT_SIMPLE,
                new BigDecimal("0.12"),
                PaymentFrequency.MONTHLY,
                6,
                LocalDate.of(2026, 12, 15)
        );
        ScheduleRequest french = new ScheduleRequest(
                new BigDecimal("200000.00"),
                InterestType.FRENCH_AMORTIZATION,
                new BigDecimal("0.12"),
                PaymentFrequency.MONTHLY,
                6,
                LocalDate.of(2026, 12, 15)
        );

        assertThat(calculator.calculate(french).totalInterestExpected())
                .isLessThan(calculator.calculate(flat).totalInterestExpected());
    }
}
