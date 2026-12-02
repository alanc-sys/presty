package com.presty.lender;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

public record LenderSettingsView(
        UUID lenderId,
        LendingInterestType defaultInterestType,
        BigDecimal defaultMonthlyInterestRate,
        Set<LendingFrequency> allowedFrequencies,
        BigDecimal minAmount,
        BigDecimal maxAmount,
        int minInstallments,
        int maxInstallments,
        int defaultGraceDays,
        BigDecimal defaultDailyLateFeeRate,
        Integer minCreditScore,
        boolean acceptsPublicRequests,
        String description,
        Instant updatedAt
) {
}
