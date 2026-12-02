package com.presty.lender;

import java.math.BigDecimal;
import java.util.Set;
import java.util.UUID;

/**
 * Transparent public directory entry for opt-in Bridge lenders.
 */
public record PublicLenderDirectoryItem(
        UUID lenderId,
        String displayName,
        String description,
        LendingInterestType defaultInterestType,
        BigDecimal defaultMonthlyInterestRate,
        Set<LendingFrequency> allowedFrequencies,
        BigDecimal minAmount,
        BigDecimal maxAmount,
        int minInstallments,
        int maxInstallments,
        int defaultGraceDays,
        BigDecimal defaultDailyLateFeeRate,
        Integer minCreditScore
) {
}
