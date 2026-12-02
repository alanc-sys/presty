package com.presty.loan.domain.engine;

import com.presty.loan.domain.InterestType;
import com.presty.shared.money.MoneyUtils;

import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Pure Java orchestrator for loan schedule generation.
 * Remains completely framework-free (verified by ArchUnit); wired into Spring via module configuration when needed.
 */
public final class LoanScheduleCalculator {

    private final Map<InterestType, InterestCalculationStrategy> strategies;

    public LoanScheduleCalculator() {
        this(List.of(new FlatSimpleInterestStrategy(), new FrenchAmortizationStrategy()));
    }

    public LoanScheduleCalculator(List<InterestCalculationStrategy> strategies) {
        Objects.requireNonNull(strategies, "strategies must not be null");
        Map<InterestType, InterestCalculationStrategy> registry = new EnumMap<>(InterestType.class);
        for (InterestCalculationStrategy strategy : strategies) {
            Objects.requireNonNull(strategy, "strategy must not be null");
            InterestCalculationStrategy previous = registry.put(strategy.supportedType(), strategy);
            if (previous != null) {
                throw new IllegalArgumentException(
                        "Duplicate strategy registered for interest type: " + strategy.supportedType()
                );
            }
        }
        this.strategies = Map.copyOf(registry);
    }

    public AmortizationSchedule calculate(ScheduleRequest request) {
        Objects.requireNonNull(request, "request must not be null");

        InterestCalculationStrategy strategy = strategies.get(request.interestType());
        if (strategy == null) {
            throw new IllegalArgumentException("Unsupported interest type: " + request.interestType());
        }

        BigDecimal effectivePeriodRate = request.frequency().toEffectivePeriodRate(request.monthlyInterestRate());
        List<ScheduledInstallment> installments = strategy.generateInstallments(request, effectivePeriodRate);

        BigDecimal totalPrincipal = MoneyUtils.sum(
                installments.stream().map(ScheduledInstallment::principalDue).toList()
        );
        if (!MoneyUtils.isEqual(totalPrincipal, request.principalAmount())) {
            throw new IllegalStateException(
                    "Amortization invariant violated: principal sum " + totalPrincipal
                            + " does not match requested principal " + request.principalAmount()
            );
        }

        BigDecimal totalInterest = MoneyUtils.sum(
                installments.stream().map(ScheduledInstallment::interestDue).toList()
        );
        BigDecimal totalAmount = MoneyUtils.scaleMoney(request.principalAmount().add(totalInterest));

        return new AmortizationSchedule(
                request.principalAmount(),
                request.interestType(),
                request.frequency(),
                request.monthlyInterestRate(),
                effectivePeriodRate,
                request.installmentCount(),
                totalInterest,
                totalAmount,
                installments
        );
    }
}
