package com.presty.loan.domain.engine;

import com.presty.loan.domain.InterestType;
import com.presty.shared.money.MoneyUtils;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Pure Java implementation of French Amortization (constant installment over declining principal balance).
 * Uses exact BigDecimal integer exponentiation:
 * PMT = P * r * (1 + r)^n / ((1 + r)^n - 1)
 * with zero floating-point math. Final installment absorbs any rounding residual so ending balance is exactly 0.00.
 */
public final class FrenchAmortizationStrategy implements InterestCalculationStrategy {

    private static final MathContext MC = MathContext.DECIMAL128;

    @Override
    public InterestType supportedType() {
        return InterestType.FRENCH_AMORTIZATION;
    }

    @Override
    public List<ScheduledInstallment> generateInstallments(ScheduleRequest request, BigDecimal effectivePeriodRate) {
        int n = request.installmentCount();
        BigDecimal principal = request.principalAmount();

        if (MoneyUtils.isZero(effectivePeriodRate)) {
            return generateZeroInterestSchedule(request, principal, n);
        }

        BigDecimal compoundFactor = BigDecimal.ONE.add(effectivePeriodRate, MC).pow(n, MC);
        BigDecimal numerator = principal.multiply(effectivePeriodRate, MC).multiply(compoundFactor, MC);
        BigDecimal denominator = compoundFactor.subtract(BigDecimal.ONE, MC);
        BigDecimal fixedInstallment = MoneyUtils.scaleMoney(numerator.divide(denominator, MC));

        BigDecimal remainingPrincipal = principal;
        List<ScheduledInstallment> installments = new ArrayList<>(n);

        for (int i = 1; i <= n; i++) {
            boolean isLast = (i == n);
            BigDecimal interestDue = MoneyUtils.scaleMoney(remainingPrincipal.multiply(effectivePeriodRate, MC));
            BigDecimal principalDue;

            if (isLast) {
                principalDue = MoneyUtils.scaleMoney(remainingPrincipal);
            } else {
                BigDecimal rawPrincipal = MoneyUtils.scaleMoney(fixedInstallment.subtract(interestDue));
                if (MoneyUtils.isNegative(rawPrincipal)) {
                    rawPrincipal = MoneyUtils.ZERO;
                }
                principalDue = MoneyUtils.min(rawPrincipal, remainingPrincipal);
            }

            remainingPrincipal = MoneyUtils.scaleMoney(remainingPrincipal.subtract(principalDue));
            LocalDate dueDate = request.frequency().dueDateForInstallment(request.firstDueDate(), i);
            installments.add(new ScheduledInstallment(i, dueDate, principalDue, interestDue, remainingPrincipal));
        }

        return List.copyOf(installments);
    }

    private List<ScheduledInstallment> generateZeroInterestSchedule(
            ScheduleRequest request,
            BigDecimal principal,
            int n
    ) {
        BigDecimal basePrincipal = principal.divide(
                BigDecimal.valueOf(n),
                MoneyUtils.MONEY_SCALE,
                MoneyUtils.ROUNDING_MODE
        );
        BigDecimal remainingPrincipal = principal;
        List<ScheduledInstallment> installments = new ArrayList<>(n);

        for (int i = 1; i <= n; i++) {
            boolean isLast = (i == n);
            BigDecimal principalDue = isLast
                    ? MoneyUtils.scaleMoney(remainingPrincipal)
                    : MoneyUtils.min(basePrincipal, remainingPrincipal);
            remainingPrincipal = MoneyUtils.scaleMoney(remainingPrincipal.subtract(principalDue));

            LocalDate dueDate = request.frequency().dueDateForInstallment(request.firstDueDate(), i);
            installments.add(new ScheduledInstallment(i, dueDate, principalDue, MoneyUtils.ZERO, remainingPrincipal));
        }
        return List.copyOf(installments);
    }
}
