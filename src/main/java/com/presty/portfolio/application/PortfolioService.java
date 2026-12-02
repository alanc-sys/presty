package com.presty.portfolio.application;

import com.presty.identity.AuthenticatedUser;
import com.presty.identity.IdentityFacade;
import com.presty.identity.IdentityProfileView;
import com.presty.ledger.LedgerEntryType;
import com.presty.ledger.LedgerFacade;
import com.presty.lender.LenderFacade;
import com.presty.lender.LenderSummary;
import com.presty.loan.InstallmentStatus;
import com.presty.loan.InstallmentView;
import com.presty.loan.LoanFacade;
import com.presty.loan.LoanStatus;
import com.presty.loan.LoanView;
import com.presty.portfolio.PortfolioSummaryView;
import com.presty.portfolio.UpcomingDueInstallmentView;
import com.presty.shared.config.PrestyProperties;
import com.presty.shared.error.BusinessRuleException;
import com.presty.shared.money.MoneyUtils;
import com.presty.shared.time.BusinessClock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Read-only portfolio analytics service strictly scoped by authenticated lender_id.
 * Never mutates loans, installments, payments, or ledger entries.
 */
@Service
@Transactional(readOnly = true)
public class PortfolioService {

    public static final int MAX_UPCOMING_DAYS = 90;

    private final LenderFacade lenderFacade;
    private final LoanFacade loanFacade;
    private final LedgerFacade ledgerFacade;
    private final IdentityFacade identityFacade;
    private final PrestyProperties properties;
    private final BusinessClock clock;

    public PortfolioService(
            LenderFacade lenderFacade,
            LoanFacade loanFacade,
            LedgerFacade ledgerFacade,
            IdentityFacade identityFacade,
            PrestyProperties properties,
            BusinessClock clock
    ) {
        this.lenderFacade = lenderFacade;
        this.loanFacade = loanFacade;
        this.ledgerFacade = ledgerFacade;
        this.identityFacade = identityFacade;
        this.properties = properties;
        this.clock = clock;
    }

    public PortfolioSummaryView getSummary(AuthenticatedUser actor) {
        LenderSummary lender = lenderFacade.getLenderByUserId(actor.userId());
        LocalDate today = clock.today();

        List<LoanView> loans = loanFacade.getLoansByLender(lender.id());

        int pendingApproval = 0;
        int active = 0;
        int delinquent = 0;
        int paidOff = 0;
        int rejected = 0;
        int cancelled = 0;

        for (LoanView loan : loans) {
            switch (loan.status()) {
                case PENDING_APPROVAL -> pendingApproval++;
                case ACTIVE -> active++;
                case DELINQUENT -> delinquent++;
                case PAID_OFF -> paidOff++;
                case REJECTED -> rejected++;
                case CANCELLED -> cancelled++;
            }
        }

        List<UUID> disbursedLoanIds = loans.stream()
                .filter(l -> l.status() == LoanStatus.ACTIVE
                        || l.status() == LoanStatus.DELINQUENT
                        || l.status() == LoanStatus.PAID_OFF)
                .map(LoanView::id)
                .toList();

        BigDecimal principalDeployed = ledgerFacade.sumAmountsByLoansAndTypes(
                disbursedLoanIds, List.of(LedgerEntryType.DISBURSEMENT)
        );
        BigDecimal principalRecovered = normalizeZero(ledgerFacade.sumAmountsByLoansAndTypes(
                disbursedLoanIds, List.of(LedgerEntryType.PAYMENT_PRINCIPAL, LedgerEntryType.REVERSAL_PRINCIPAL)
        ).negate());
        BigDecimal principalOutstanding = MoneyUtils.scaleMoney(principalDeployed.subtract(principalRecovered));

        BigDecimal interestExpected = ledgerFacade.sumAmountsByLoansAndTypes(
                disbursedLoanIds, List.of(LedgerEntryType.INTEREST_SCHEDULED)
        );
        BigDecimal interestCollected = normalizeZero(ledgerFacade.sumAmountsByLoansAndTypes(
                disbursedLoanIds, List.of(LedgerEntryType.PAYMENT_INTEREST, LedgerEntryType.REVERSAL_INTEREST)
        ).negate());
        BigDecimal interestOutstanding = MoneyUtils.scaleMoney(interestExpected.subtract(interestCollected));

        BigDecimal lateFeesAccrued = ledgerFacade.sumAmountsByLoansAndTypes(
                disbursedLoanIds, List.of(LedgerEntryType.LATE_FEE_ACCRUED)
        );
        BigDecimal lateFeesCollected = normalizeZero(ledgerFacade.sumAmountsByLoansAndTypes(
                disbursedLoanIds, List.of(LedgerEntryType.PAYMENT_LATE_FEE, LedgerEntryType.REVERSAL_LATE_FEE)
        ).negate());
        BigDecimal lateFeesWaived = normalizeZero(ledgerFacade.sumAmountsByLoansAndTypes(
                disbursedLoanIds, List.of(LedgerEntryType.LATE_FEE_WAIVED)
        ).negate());
        BigDecimal lateFeesOutstanding = MoneyUtils.scaleMoney(
                lateFeesAccrued.subtract(lateFeesCollected).subtract(lateFeesWaived)
        );

        BigDecimal totalReceivableBalance = ledgerFacade.sumAmountsByLoansAndTypes(
                disbursedLoanIds, List.of(LedgerEntryType.values())
        );

        Map<UUID, LoanView> openLoansById = loans.stream()
                .filter(LoanView::isOpenForPayments)
                .collect(Collectors.toMap(LoanView::id, Function.identity()));

        List<InstallmentView> openLoanInstallments = loanFacade.getInstallmentsByLoanIds(
                openLoansById.keySet().stream().toList()
        );

        BigDecimal overdueAmount = MoneyUtils.ZERO;
        int overdueInstallmentsCount = 0;

        for (InstallmentView inst : openLoanInstallments) {
            if (inst.status() == InstallmentStatus.PAID) {
                continue;
            }
            LoanView loan = openLoansById.get(inst.loanId());
            int graceDays = loan == null ? 0 : loan.graceDays();
            boolean isOverdue = inst.status() == InstallmentStatus.OVERDUE
                    || today.isAfter(inst.dueDate().plusDays(graceDays));
            if (isOverdue) {
                overdueInstallmentsCount++;
                overdueAmount = MoneyUtils.scaleMoney(overdueAmount.add(inst.totalRemaining()));
            }
        }

        return new PortfolioSummaryView(
                lender.id(),
                properties.currency(),
                today,
                loans.size(),
                pendingApproval,
                active,
                delinquent,
                paidOff,
                rejected,
                cancelled,
                MoneyUtils.scaleMoney(principalDeployed),
                principalRecovered,
                principalOutstanding,
                MoneyUtils.scaleMoney(interestExpected),
                interestCollected,
                interestOutstanding,
                MoneyUtils.scaleMoney(lateFeesAccrued),
                lateFeesCollected,
                lateFeesWaived,
                lateFeesOutstanding,
                MoneyUtils.scaleMoney(totalReceivableBalance),
                overdueAmount,
                overdueInstallmentsCount
        );
    }

    public List<UpcomingDueInstallmentView> getUpcomingDue(AuthenticatedUser actor, int days) {
        if (days < 0 || days > MAX_UPCOMING_DAYS) {
            throw new BusinessRuleException(
                    "INVALID_PORTFOLIO_WINDOW",
                    "Upcoming due window 'days' must be between 0 and " + MAX_UPCOMING_DAYS
            );
        }

        LenderSummary lender = lenderFacade.getLenderByUserId(actor.userId());
        LocalDate today = clock.today();
        LocalDate cutoffDate = today.plusDays(days);

        List<InstallmentView> installments = loanFacade.findOpenInstallmentsForLenderDueOnOrBefore(
                lender.id(), cutoffDate
        );
        if (installments.isEmpty()) {
            return List.of();
        }

        Map<UUID, LoanView> loansById = loanFacade.getLoansByLender(lender.id()).stream()
                .collect(Collectors.toMap(LoanView::id, Function.identity()));
        Map<UUID, IdentityProfileView> borrowerCache = new HashMap<>();

        return installments.stream()
                .map(inst -> {
                    LoanView loan = loansById.get(inst.loanId());
                    UUID borrowerId = loan != null ? loan.borrowerUserId() : null;
                    IdentityProfileView borrower = borrowerId == null
                            ? null
                            : borrowerCache.computeIfAbsent(borrowerId, identityFacade::getIdentityProfile);

                    long daysUntilDue = ChronoUnit.DAYS.between(today, inst.dueDate());
                    boolean overdue = inst.status() == InstallmentStatus.OVERDUE || inst.dueDate().isBefore(today);

                    return new UpcomingDueInstallmentView(
                            inst.id(),
                            inst.loanId(),
                            borrowerId,
                            borrower == null ? null : borrower.fullName(),
                            borrower == null ? null : borrower.phone(),
                            inst.installmentNumber(),
                            inst.dueDate(),
                            daysUntilDue,
                            overdue,
                            inst.status(),
                            inst.remainingPrincipal(),
                            inst.remainingInterest(),
                            inst.remainingLateFee(),
                            inst.totalRemaining()
                    );
                })
                .toList();
    }

    private static BigDecimal normalizeZero(BigDecimal amount) {
        return MoneyUtils.isZero(amount) ? MoneyUtils.ZERO : MoneyUtils.scaleMoney(amount);
    }
}
