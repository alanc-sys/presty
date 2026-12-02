package com.presty.loan.domain.engine;

import com.presty.loan.domain.InterestType;

import java.math.BigDecimal;
import java.util.List;

/**
 * Strategy contract for pure Java amortization engines (framework-free).
 */
public interface InterestCalculationStrategy {

    InterestType supportedType();

    List<ScheduledInstallment> generateInstallments(ScheduleRequest request, BigDecimal effectivePeriodRate);
}
