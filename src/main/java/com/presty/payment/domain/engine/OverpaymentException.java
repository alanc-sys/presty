package com.presty.payment.domain.engine;

import com.presty.shared.money.MoneyUtils;

import java.math.BigDecimal;

/**
 * Pure Java domain exception thrown when a payment exceeds the exact total remaining debt on a loan.
 */
public final class OverpaymentException extends RuntimeException {

    private final BigDecimal requestedAmount;
    private final BigDecimal exactPayoffBalance;

    public OverpaymentException(BigDecimal requestedAmount, BigDecimal exactPayoffBalance) {
        super("Payment amount " + MoneyUtils.scaleMoney(requestedAmount)
                + " exceeds total remaining payoff balance " + MoneyUtils.scaleMoney(exactPayoffBalance));
        this.requestedAmount = MoneyUtils.scaleMoney(requestedAmount);
        this.exactPayoffBalance = MoneyUtils.scaleMoney(exactPayoffBalance);
    }

    public BigDecimal getRequestedAmount() {
        return requestedAmount;
    }

    public BigDecimal getExactPayoffBalance() {
        return exactPayoffBalance;
    }
}
