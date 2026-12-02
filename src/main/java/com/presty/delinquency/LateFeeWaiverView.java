package com.presty.delinquency;

import com.presty.loan.LoanStatus;

import java.math.BigDecimal;
import java.util.UUID;

public record LateFeeWaiverView(
        UUID loanId,
        UUID installmentId,
        BigDecimal waivedAmount,
        UUID ledgerEntryId,
        LoanStatus loanStatus
) {
}
