package com.presty.loan.domain.engine;

import com.presty.loan.domain.InterestType;
import com.presty.shared.money.MoneyUtils;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Pure Java implementation of Flat Simple Interest:
 * total interest = principal * effectivePeriodRate * installmentCount,
 * distributed evenly across installments with rounding residuals absorbed in the final installment.
 */
public final class FlatSimpleInterestStrategy implements InterestCalculationStrategy {

    private static final MathContext MC = MathContext.DECIMAL128;

    @Override
    public InterestType supportedType() {
        return InterestType.FLAT_SIMPLE;
    }

    @Override
    public List<ScheduledInstallment> generateInstallments(ScheduleRequest request, BigDecimal effectivePeriodRate) {
        int n = request.installmentCount();
        BigDecimal count = BigDecimal.valueOf(n);
        BigDecimal principal = request.principalAmount();

        BigDecimal totalInterest = MoneyUtils.isZero(effectivePeriodRate)
                ? MoneyUtils.ZERO
                : MoneyUtils.scaleMoney(principal.multiply(effectivePeriodRate, MC).multiply(count, MC));

        BigDecimal basePrincipal = principal.divide(count, MoneyUtils.MONEY_SCALE, MoneyUtils.ROUNDING_MODE);
        BigDecimal baseInterest = totalInterest.divide(count, MoneyUtils.MONEY_SCALE, MoneyUtils.ROUNDING_MODE);

        BigDecimal remainingPrincipal = principal;
        BigDecimal remainingInterest = totalInterest;
        List<ScheduledInstallment> installments = new ArrayList<>(n);

        for (int i = 1; i <= n; i++) {
            boolean isLast = (i == n);
            BigDecimal principalDue = isLast
                    ? MoneyUtils.scaleMoney(remainingPrincipal)
                    : MoneyUtils.min(basePrincipal, remainingPrincipal);
            BigDecimal interestDue = isLast
                    ? MoneyUtils.scaleMoney(remainingInterest)
                    : MoneyUtils.min(baseInterest, remainingInterest);

            remainingPrincipal = MoneyUtils.scaleMoney(remainingPrincipal.subtract(principalDue));
            remainingInterest = MoneyUtils.scaleMoney(remainingInterest.subtract(interestDue));

            LocalDate dueDate = request.frequency().dueDateForInstallment(request.firstDueDate(), i);
            installments.add(new ScheduledInstallment(i, dueDate, principalDue, interestDue, remainingPrincipal));
        }

        return List.copyOf(installments);
    }
}
