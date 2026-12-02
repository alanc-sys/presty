package com.presty.loan.domain.engine;

import com.presty.loan.domain.InterestType;
import com.presty.loan.domain.PaymentFrequency;
import com.presty.shared.money.MoneyUtils;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class FlatSimpleInterestStrategyTest {

    private final LoanScheduleCalculator calculator = new LoanScheduleCalculator();

    @Test
    void calculatesExactMonthlyFlatScheduleForDivisiblePrincipal() {
        ScheduleRequest request = new ScheduleRequest(
                new BigDecimal("100000.00"),
                InterestType.FLAT_SIMPLE,
                new BigDecimal("0.10"),
                PaymentFrequency.MONTHLY,
                4,
                LocalDate.of(2026, 12, 15)
        );

        AmortizationSchedule schedule = calculator.calculate(request);

        assertThat(schedule.effectivePeriodRate()).isEqualTo(new BigDecimal("0.100000"));
        assertThat(schedule.totalInterestExpected()).isEqualTo(new BigDecimal("40000.00"));
        assertThat(schedule.totalAmountExpected()).isEqualTo(new BigDecimal("140000.00"));
        assertThat(schedule.installments()).hasSize(4);

        assertThat(schedule.installments().get(0).dueDate()).isEqualTo(LocalDate.of(2026, 12, 15));
        assertThat(schedule.installments().get(0).principalDue()).isEqualTo(new BigDecimal("25000.00"));
        assertThat(schedule.installments().get(0).interestDue()).isEqualTo(new BigDecimal("10000.00"));
        assertThat(schedule.installments().get(0).totalDue()).isEqualTo(new BigDecimal("35000.00"));
        assertThat(schedule.installments().get(0).remainingPrincipalAfter()).isEqualTo(new BigDecimal("75000.00"));

        assertThat(schedule.installments().get(3).dueDate()).isEqualTo(LocalDate.of(2027, 3, 15));
        assertThat(schedule.installments().get(3).remainingPrincipalAfter()).isEqualTo(MoneyUtils.ZERO);
    }

    @Test
    void absorbsRoundingResidualsInFinalInstallment() {
        ScheduleRequest request = new ScheduleRequest(
                new BigDecimal("100000.00"),
                InterestType.FLAT_SIMPLE,
                new BigDecimal("0.10"),
                PaymentFrequency.MONTHLY,
                3,
                LocalDate.of(2026, 12, 1)
        );

        AmortizationSchedule schedule = calculator.calculate(request);

        assertThat(schedule.installments().get(0).principalDue()).isEqualTo(new BigDecimal("33333.33"));
        assertThat(schedule.installments().get(1).principalDue()).isEqualTo(new BigDecimal("33333.33"));
        assertThat(schedule.installments().get(2).principalDue()).isEqualTo(new BigDecimal("33333.34"));
        assertThat(schedule.installments().get(2).remainingPrincipalAfter()).isEqualTo(MoneyUtils.ZERO);

        BigDecimal principalSum = MoneyUtils.sum(
                schedule.installments().stream().map(ScheduledInstallment::principalDue).toList()
        );
        assertThat(principalSum).isEqualTo(new BigDecimal("100000.00"));
        assertThat(schedule.totalInterestExpected()).isEqualTo(new BigDecimal("30000.00"));
    }

    @Test
    void convertsMonthlyRateForBiweeklyAndWeeklyFrequencies() {
        ScheduleRequest biweekly = new ScheduleRequest(
                new BigDecimal("80000.00"),
                InterestType.FLAT_SIMPLE,
                new BigDecimal("0.10"),
                PaymentFrequency.BIWEEKLY,
                4,
                LocalDate.of(2026, 12, 1)
        );
        AmortizationSchedule biweeklySchedule = calculator.calculate(biweekly);

        assertThat(biweeklySchedule.effectivePeriodRate()).isEqualTo(new BigDecimal("0.050000"));
        assertThat(biweeklySchedule.totalInterestExpected()).isEqualTo(new BigDecimal("16000.00"));
        assertThat(biweeklySchedule.installments().get(1).dueDate()).isEqualTo(LocalDate.of(2026, 12, 15));

        ScheduleRequest weekly = new ScheduleRequest(
                new BigDecimal("80000.00"),
                InterestType.FLAT_SIMPLE,
                new BigDecimal("0.10"),
                PaymentFrequency.WEEKLY,
                4,
                LocalDate.of(2026, 12, 1)
        );
        AmortizationSchedule weeklySchedule = calculator.calculate(weekly);

        assertThat(weeklySchedule.effectivePeriodRate()).isEqualTo(new BigDecimal("0.025000"));
        assertThat(weeklySchedule.totalInterestExpected()).isEqualTo(new BigDecimal("8000.00"));
        assertThat(weeklySchedule.installments().get(1).dueDate()).isEqualTo(LocalDate.of(2026, 12, 8));
    }

    @Test
    void supportsZeroInterestRate() {
        ScheduleRequest request = new ScheduleRequest(
                new BigDecimal("50000.00"),
                InterestType.FLAT_SIMPLE,
                BigDecimal.ZERO,
                PaymentFrequency.MONTHLY,
                2,
                LocalDate.of(2026, 12, 10)
        );

        AmortizationSchedule schedule = calculator.calculate(request);

        assertThat(schedule.totalInterestExpected()).isEqualTo(MoneyUtils.ZERO);
        assertThat(schedule.totalAmountExpected()).isEqualTo(new BigDecimal("50000.00"));
        assertThat(schedule.installments())
                .allSatisfy(inst -> assertThat(inst.interestDue()).isEqualTo(MoneyUtils.ZERO));
    }
}
