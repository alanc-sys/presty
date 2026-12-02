package com.presty.loan.application;

import com.presty.loan.InstallmentStatus;
import com.presty.loan.InstallmentView;
import com.presty.loan.LoanFacade;
import com.presty.loan.LoanStatus;
import com.presty.loan.LoanView;
import com.presty.loan.domain.Installment;
import com.presty.loan.domain.Loan;
import com.presty.loan.persistence.InstallmentRepository;
import com.presty.loan.persistence.LoanRepository;
import com.presty.shared.error.BusinessRuleException;
import com.presty.shared.error.ResourceNotFoundException;
import com.presty.shared.time.BusinessClock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Service
public class LoanFacadeService implements LoanFacade {

    private final LoanRepository loanRepository;
    private final InstallmentRepository installmentRepository;
    private final BusinessClock clock;

    public LoanFacadeService(
            LoanRepository loanRepository,
            InstallmentRepository installmentRepository,
            BusinessClock clock
    ) {
        this.loanRepository = loanRepository;
        this.installmentRepository = installmentRepository;
        this.clock = clock;
    }

    @Override
    @Transactional
    public LoanView lockLoanForUpdate(UUID loanId) {
        return loanRepository.findByIdForUpdate(loanId)
                .map(Loan::toView)
                .orElseThrow(() -> new ResourceNotFoundException("LOAN_NOT_FOUND", "Loan not found: " + loanId));
    }

    @Override
    @Transactional(readOnly = true)
    public LoanView getLoanById(UUID loanId) {
        return loanRepository.findById(loanId)
                .map(Loan::toView)
                .orElseThrow(() -> new ResourceNotFoundException("LOAN_NOT_FOUND", "Loan not found: " + loanId));
    }

    @Override
    @Transactional(readOnly = true)
    public List<InstallmentView> getInstallmentsForLoan(UUID loanId) {
        return installmentRepository.findByLoanIdOrderByInstallmentNumberAsc(loanId)
                .stream()
                .map(Installment::toView)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<InstallmentView> getOpenInstallmentsForLoan(UUID loanId) {
        return installmentRepository.findByLoanIdAndStatusNotOrderByInstallmentNumberAsc(loanId, InstallmentStatus.PAID)
                .stream()
                .map(Installment::toView)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<LoanView> getLoansByBorrower(UUID borrowerUserId) {
        return loanRepository.findByBorrowerUserIdOrderByCreatedAtDesc(borrowerUserId)
                .stream()
                .map(Loan::toView)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<LoanView> getLoansByLender(UUID lenderId) {
        return loanRepository.findByLenderIdOrderByCreatedAtDesc(lenderId)
                .stream()
                .map(Loan::toView)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<InstallmentView> getInstallmentsByLoanIds(List<UUID> loanIds) {
        if (loanIds == null || loanIds.isEmpty()) {
            return List.of();
        }
        return installmentRepository.findByLoanIdInOrderByDueDateAscInstallmentNumberAsc(loanIds)
                .stream()
                .map(Installment::toView)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<InstallmentView> findOpenInstallmentsDueOnOrBefore(LocalDate cutoffDate) {
        return installmentRepository.findOpenDueOnOrBefore(cutoffDate)
                .stream()
                .map(Installment::toView)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<InstallmentView> findOpenInstallmentsForLenderDueOnOrBefore(UUID lenderId, LocalDate cutoffDate) {
        return installmentRepository.findOpenForLenderDueOnOrBefore(lenderId, cutoffDate)
                .stream()
                .map(Installment::toView)
                .toList();
    }

    @Override
    @Transactional
    public void applyInstallmentPayment(
            UUID installmentId,
            BigDecimal lateFeeApplied,
            BigDecimal interestApplied,
            BigDecimal principalApplied,
            LocalDate paymentDate,
            int graceDays,
            Instant paidAt
    ) {
        Installment installment = getInstallmentOrThrow(installmentId);
        installment.applyPayment(lateFeeApplied, interestApplied, principalApplied, paymentDate, graceDays, paidAt);
        installmentRepository.save(installment);
    }

    @Override
    @Transactional
    public void reverseInstallmentPayment(
            UUID installmentId,
            BigDecimal lateFeeReversed,
            BigDecimal interestReversed,
            BigDecimal principalReversed,
            LocalDate today,
            int graceDays
    ) {
        Installment installment = getInstallmentOrThrow(installmentId);
        installment.reversePayment(lateFeeReversed, interestReversed, principalReversed, today, graceDays);
        installmentRepository.save(installment);
    }

    @Override
    @Transactional
    public void recordLateFeeAccrual(UUID installmentId, BigDecimal accruedAmount) {
        Installment installment = getInstallmentOrThrow(installmentId);
        installment.accrueLateFee(accruedAmount);
        installmentRepository.save(installment);
    }

    @Override
    @Transactional
    public BigDecimal waiveInstallmentLateFee(
            UUID loanId,
            UUID installmentId,
            BigDecimal amount,
            LocalDate today,
            int graceDays
    ) {
        Installment installment = getInstallmentOrThrow(installmentId);
        if (!installment.getLoanId().equals(loanId)) {
            throw new BusinessRuleException(
                    "INSTALLMENT_LOAN_MISMATCH",
                    "Installment does not belong to the specified loan"
            );
        }
        BigDecimal waived = installment.waiveLateFee(amount, today, graceDays);
        installmentRepository.save(installment);
        return waived;
    }

    @Override
    @Transactional
    public LoanStatus refreshLoanStatus(UUID loanId, LocalDate today) {
        Loan loan = loanRepository.findById(loanId)
                .orElseThrow(() -> new ResourceNotFoundException("LOAN_NOT_FOUND", "Loan not found: " + loanId));

        if (loan.getStatus() == LoanStatus.PENDING_APPROVAL
                || loan.getStatus() == LoanStatus.REJECTED
                || loan.getStatus() == LoanStatus.CANCELLED) {
            return loan.getStatus();
        }

        List<Installment> installments = installmentRepository.findByLoanIdOrderByInstallmentNumberAsc(loanId);
        boolean allPaid = !installments.isEmpty()
                && installments.stream().allMatch(i -> i.getStatus() == InstallmentStatus.PAID);
        boolean anyOverdue = installments.stream().anyMatch(i ->
                i.getStatus() == InstallmentStatus.OVERDUE
                        || (i.getStatus() != InstallmentStatus.PAID
                        && today.isAfter(i.getDueDate().plusDays(loan.getGraceDays())))
        );

        LoanStatus target = allPaid
                ? LoanStatus.PAID_OFF
                : (anyOverdue ? LoanStatus.DELINQUENT : LoanStatus.ACTIVE);

        if (loan.getStatus() != target) {
            loan.updateStatus(target, clock.now());
            loanRepository.save(loan);
        }
        return target;
    }

    private Installment getInstallmentOrThrow(UUID installmentId) {
        return installmentRepository.findById(installmentId)
                .orElseThrow(() -> new ResourceNotFoundException("INSTALLMENT_NOT_FOUND", "Installment not found: " + installmentId));
    }
}
