package com.presty.delinquency;

import java.math.BigDecimal;
import java.time.LocalDate;

public record DelinquencyRunResult(
        LocalDate runDate,
        int loansProcessed,
        int accrualsCreated,
        BigDecimal totalAccruedAmount
) {
}
