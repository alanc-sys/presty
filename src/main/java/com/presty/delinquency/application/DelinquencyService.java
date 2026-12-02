package com.presty.delinquency.application;

import com.presty.delinquency.DelinquencyRunResult;
import com.presty.delinquency.LateFeeWaiverView;
import com.presty.delinquency.domain.LateFeeAccrual;
import com.presty.delinquency.persistence.LateFeeAccrualRepository;
import com.presty.ledger.LedgerEntryCommand;
import com.presty.ledger.LedgerEntryType;
import com.presty.ledger.LedgerEntryView;
import com.presty.ledger.LedgerFacade;
import com.presty.lender.LenderFacade;
import com.presty.lender.LenderSummary;
import com.presty.loan.InstallmentView;
import com.presty.loan.LoanFacade;
import com.presty.loan.LoanStatus;
import com.presty.loan.LoanView;
import com.presty.shared.error.ForbiddenOperationException;
import com.presty.shared.idempotency.IdempotencyResult;
import com.presty.shared.idempotency.IdempotencyService;
import com.presty.shared.money.MoneyUtils;
import com.presty.shared.time.BusinessClock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class DelinquencyService {

    private final LateFeeAccrualRepository accrualRepository;
    private final LoanFacade loanFacade;
    private final LenderFacade lenderFacade;
    private final LedgerFacade ledgerFacade;
    private final IdempotencyService idempotencyService;
    private final BusinessClock clock;
    private final TransactionTemplate perLoanTx;

    public DelinquencyService(
            LateFeeAccrualRepository accrualRepository,
            LoanFacade loanFacade,
            LenderFacade lenderFacade,
            LedgerFacade ledgerFacade,
            IdempotencyService idempotencyService,
            BusinessClock clock,
            PlatformTransactionManager transactionManager
    ) {
        this.accrualRepository = accrualRepository;
        this.loanFacade = loanFacade;
        this.lenderFacade = lenderFacade;
        this.ledgerFacade = ledgerFacade;
        this.idempotencyService = idempotencyService;
        this.clock = clock;
        this.perLoanTx = new TransactionTemplate(transactionManager);
        this.perLoanTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public DelinquencyRunResult accrueDailyLateFees(LocalDate runDate) {
        LocalDate effectiveDate = runDate != null ? runDate : clock.today();
        List<InstallmentView> candidates = loanFacade.findOpenInstallmentsDueOnOrBefore(effectiveDate.minusDays(1));

        Set<UUID> affectedLoanIds = new LinkedHashSet<>();
        for (InstallmentView inst : candidates) {
            affectedLoanIds.add(inst.loanId());
        }

        int loansProcessed = 0;
        int accrualsCreated = 0;
        BigDecimal totalAccrued = MoneyUtils.ZERO;

        for (UUID loanId : affectedLoanIds) {
            LoanAccrualSummary summary = perLoanTx.execute(status -> accrueForSingleLoan(loanId, effectiveDate));
            if (summary != null) {
                loansProcessed++;
                accrualsCreated += summary.accrualsCreated();
                totalAccrued = MoneyUtils.scaleMoney(totalAccrued.add(summary.totalAccrued()));
            }
        }

        return new DelinquencyRunResult(effectiveDate, loansProcessed, accrualsCreated, totalAccrued);
    }

    @Transactional
    public IdempotencyResult<LateFeeWaiverView> waiveLateFee(
            UUID loanId,
            UUID installmentId,
            UUID lenderUserId,
            String idempotencyKey,
            BigDecimal amount,
            String reason
    ) {
        String endpoint = "POST /api/v1/loans/" + loanId + "/installments/" + installmentId + "/waive-late-fee";
        Map<String, Object> payload = Map.of(
                "loanId", loanId,
                "installmentId", installmentId,
                "amount", MoneyUtils.scaleMoney(amount),
                "reason", reason.trim()
        );

        return idempotencyService.execute(
                idempotencyKey,
                lenderUserId,
                endpoint,
                payload,
                200,
                LateFeeWaiverView.class,
                () -> doWaiveLateFee(loanId, installmentId, lenderUserId, amount, reason.trim())
        );
    }

    private LoanAccrualSummary accrueForSingleLoan(UUID loanId, LocalDate runDate) {
        LoanView loan = loanFacade.lockLoanForUpdate(loanId);
        if (!loan.isOpenForPayments()) {
            return new LoanAccrualSummary(0, MoneyUtils.ZERO);
        }

        List<InstallmentView> openInstallments = loanFacade.getOpenInstallmentsForLoan(loanId);
        int created = 0;
        BigDecimal loanTotalAccrued = MoneyUtils.ZERO;

        for (InstallmentView inst : openInstallments) {
            LocalDate graceDeadline = inst.dueDate().plusDays(loan.graceDays());
            if (!runDate.isAfter(graceDeadline)) {
                continue;
            }
            if (accrualRepository.existsByInstallmentIdAndAccrualDate(inst.id(), runDate)) {
                continue;
            }

            BigDecimal overdueBase = inst.overdueBaseAmount();
            if (MoneyUtils.isPositive(overdueBase) && MoneyUtils.isPositive(loan.dailyLateFeeRate())) {
                BigDecimal accrued = MoneyUtils.scaleMoney(overdueBase.multiply(loan.dailyLateFeeRate()));
                if (MoneyUtils.isPositive(accrued)) {
                    LedgerEntryView entry = ledgerFacade.recordEntry(new LedgerEntryCommand(
                            loanId,
                            null,
                            inst.id(),
                            LedgerEntryType.LATE_FEE_ACCRUED,
                            accrued,
                            null,
                            "Daily late fee accrued for installment #" + inst.installmentNumber() + " on " + runDate,
                            null
                    ));

                    accrualRepository.saveAndFlush(new LateFeeAccrual(
                            UUID.randomUUID(),
                            loanId,
                            inst.id(),
                            runDate,
                            overdueBase,
                            loan.dailyLateFeeRate(),
                            accrued,
                            entry.id(),
                            clock.now()
                    ));

                    loanFacade.recordLateFeeAccrual(inst.id(), accrued);
                    created++;
                    loanTotalAccrued = MoneyUtils.scaleMoney(loanTotalAccrued.add(accrued));
                }
            }
        }

        loanFacade.refreshLoanStatus(loanId, runDate);
        return new LoanAccrualSummary(created, loanTotalAccrued);
    }

    private LateFeeWaiverView doWaiveLateFee(
            UUID loanId,
            UUID installmentId,
            UUID lenderUserId,
            BigDecimal amount,
            String reason
    ) {
        LenderSummary lender = lenderFacade.getLenderByUserId(lenderUserId);
        if (!lender.isOperational()) {
            throw new ForbiddenOperationException("LENDER_NOT_APPROVED", "Lender account must be APPROVED and active");
        }

        LoanView lockedLoan = loanFacade.lockLoanForUpdate(loanId);
        if (!lockedLoan.lenderId().equals(lender.id())) {
            throw new ForbiddenOperationException("LOAN_ACCESS_DENIED", "You do not own this loan");
        }

        LocalDate today = clock.today();
        BigDecimal waived = loanFacade.waiveInstallmentLateFee(loanId, installmentId, amount, today, lockedLoan.graceDays());

        LedgerEntryView entry = ledgerFacade.recordEntry(new LedgerEntryCommand(
                loanId,
                null,
                installmentId,
                LedgerEntryType.LATE_FEE_WAIVED,
                waived.negate(),
                null,
                "Manual late fee waiver: " + reason,
                lenderUserId
        ));

        LoanStatus updatedStatus = loanFacade.refreshLoanStatus(loanId, today);
        return new LateFeeWaiverView(loanId, installmentId, waived, entry.id(), updatedStatus);
    }

    private record LoanAccrualSummary(int accrualsCreated, BigDecimal totalAccrued) {
    }
}
