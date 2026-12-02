package com.presty.loan.domain.engine;

import com.presty.loan.domain.InterestType;
import com.presty.loan.domain.PaymentFrequency;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LoanScheduleCalculatorTest {

    private final LoanScheduleCalculator calculator = new LoanScheduleCalculator();

    @Test
    void handlesMonthEndCalendarProgressionForMonthlyLoans() {
        ScheduleRequest request = new ScheduleRequest(
                new BigDecimal("90000.00"),
                InterestType.FLAT_SIMPLE,
                new BigDecimal("0.05"),
                PaymentFrequency.MONTHLY,
                3,
                LocalDate.of(2026, 1, 31)
        );

        AmortizationSchedule schedule = calculator.calculate(request);

        assertThat(schedule.installments())
                .extracting(ScheduledInstallment::dueDate)
                .containsExactly(
                        LocalDate.of(2026, 1, 31),
                        LocalDate.of(2026, 2, 28),
                        LocalDate.of(2026, 3, 31)
                );
    }

    @Test
    void rejectsInvalidScheduleInputs() {
        LocalDate dueDate = LocalDate.of(2026, 12, 15);

        assertThatThrownBy(() -> new ScheduleRequest(
                BigDecimal.ZERO,
                InterestType.FLAT_SIMPLE,
                new BigDecimal("0.10"),
                PaymentFrequency.MONTHLY,
                3,
                dueDate
        )).isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> new ScheduleRequest(
                new BigDecimal("10000.00"),
                InterestType.FRENCH_AMORTIZATION,
                new BigDecimal("-0.01"),
                PaymentFrequency.MONTHLY,
                3,
                dueDate
        )).isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> new ScheduleRequest(
                new BigDecimal("10000.00"),
                InterestType.FRENCH_AMORTIZATION,
                new BigDecimal("0.10"),
                PaymentFrequency.MONTHLY,
                0,
                dueDate
        )).isInstanceOf(IllegalArgumentException.class);
    }
}
