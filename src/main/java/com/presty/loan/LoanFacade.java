package com.presty.loan;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Public cross-module facade for locking loans, reading/updating installments, and querying borrower/lender portfolios.
 */
public interface LoanFacade {

    /**
     * Acquires a PostgreSQL pessimistic write lock (SELECT ... FOR UPDATE) on the target loan.
     * Must be invoked inside an active transaction.
     */
    LoanView lockLoanForUpdate(UUID loanId);

    LoanView getLoanById(UUID loanId);

    List<InstallmentView> getInstallmentsForLoan(UUID loanId);

    List<InstallmentView> getOpenInstallmentsForLoan(UUID loanId);

    List<LoanView> getLoansByBorrower(UUID borrowerUserId);

    List<LoanView> getLoansByLender(UUID lenderId);

    List<InstallmentView> getInstallmentsByLoanIds(List<UUID> loanIds);

    List<InstallmentView> findOpenInstallmentsDueOnOrBefore(LocalDate cutoffDate);

    List<InstallmentView> findOpenInstallmentsForLenderDueOnOrBefore(UUID lenderId, LocalDate cutoffDate);

    void applyInstallmentPayment(
            UUID installmentId,
            BigDecimal lateFeeApplied,
            BigDecimal interestApplied,
            BigDecimal principalApplied,
            LocalDate paymentDate,
            int graceDays,
            Instant paidAt
    );

    void reverseInstallmentPayment(
            UUID installmentId,
            BigDecimal lateFeeReversed,
            BigDecimal interestReversed,
            BigDecimal principalReversed,
            LocalDate today,
            int graceDays
    );

    void recordLateFeeAccrual(UUID installmentId, BigDecimal accruedAmount);

    /**
     * Waives up to the remaining unpaid late fee on an installment and returns the exact waived amount.
     */
    BigDecimal waiveInstallmentLateFee(UUID loanId, UUID installmentId, BigDecimal amount, LocalDate today, int graceDays);

    LoanStatus refreshLoanStatus(UUID loanId, LocalDate today);
}
