package com.presty.creditprofile.application;

import com.presty.creditprofile.BcraFetchStatus;
import com.presty.creditprofile.BcraReportView;
import com.presty.creditprofile.CreditProfileFacade;
import com.presty.creditprofile.CreditProfileView;
import com.presty.creditprofile.domain.BcraCreditReport;
import com.presty.creditprofile.domain.engine.CreditMetricsInput;
import com.presty.creditprofile.domain.engine.CreditScoreCalculator;
import com.presty.creditprofile.domain.engine.ScoreBreakdown;
import com.presty.creditprofile.persistence.BcraCreditReportRepository;
import com.presty.identity.AuthenticatedUser;
import com.presty.identity.DocumentType;
import com.presty.identity.IdentityFacade;
import com.presty.identity.IdentityProfileView;
import com.presty.lender.LenderFacade;
import com.presty.lender.LenderSummary;
import com.presty.loan.InstallmentStatus;
import com.presty.loan.InstallmentView;
import com.presty.loan.LoanFacade;
import com.presty.loan.LoanStatus;
import com.presty.loan.LoanView;
import com.presty.shared.config.PrestyProperties;
import com.presty.shared.error.ForbiddenOperationException;
import com.presty.shared.time.BusinessClock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class CreditProfileService implements CreditProfileFacade {

    private static final Logger log = LoggerFactory.getLogger(CreditProfileService.class);

    private final IdentityFacade identityFacade;
    private final LenderFacade lenderFacade;
    private final LoanFacade loanFacade;
    private final BcraCreditReportRepository bcraRepository;
    private final BcraClientPort bcraClientPort;
    private final CreditScoreCalculator scoreCalculator;
    private final PrestyProperties properties;
    private final BusinessClock clock;

    public CreditProfileService(
            IdentityFacade identityFacade,
            LenderFacade lenderFacade,
            LoanFacade loanFacade,
            BcraCreditReportRepository bcraRepository,
            BcraClientPort bcraClientPort,
            CreditScoreCalculator scoreCalculator,
            PrestyProperties properties,
            BusinessClock clock
    ) {
        this.identityFacade = identityFacade;
        this.lenderFacade = lenderFacade;
        this.loanFacade = loanFacade;
        this.bcraRepository = bcraRepository;
        this.bcraClientPort = bcraClientPort;
        this.scoreCalculator = scoreCalculator;
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    @Transactional
    public CreditProfileView getOwnCreditProfile(AuthenticatedUser actor) {
        return buildCreditProfile(actor.userId());
    }

    @Override
    @Transactional
    public CreditProfileView getCreditProfileForActor(AuthenticatedUser actor, UUID targetUserId) {
        enforceAccess(actor, targetUserId);
        return buildCreditProfile(targetUserId);
    }

    private void enforceAccess(AuthenticatedUser actor, UUID targetUserId) {
        if (actor.userId().equals(targetUserId) || actor.isAdmin()) {
            return;
        }
        if (actor.isLender()) {
            LenderSummary lender = lenderFacade.getLenderByUserId(actor.userId());
            if (lenderFacade.hasDocumentAndCreditAccess(lender.id(), targetUserId)) {
                return;
            }
            throw new ForbiddenOperationException(
                    "CREDIT_PROFILE_ACCESS_DENIED",
                    "You may only view credit profiles of borrowers linked to your lender account"
            );
        }
        throw new ForbiddenOperationException(
                "CREDIT_PROFILE_ACCESS_DENIED",
                "You do not have permission to view another user's credit profile"
        );
    }

    private CreditProfileView buildCreditProfile(UUID targetUserId) {
        IdentityProfileView identity = identityFacade.getIdentityProfile(targetUserId);
        LocalDate today = clock.today();
        Instant now = clock.now();

        List<LoanView> disbursedLoans = loanFacade.getLoansByBorrower(targetUserId).stream()
                .filter(CreditProfileService::isDisbursedLoan)
                .toList();

        Map<UUID, LoanView> loanById = disbursedLoans.stream()
                .collect(Collectors.toMap(LoanView::id, Function.identity()));

        List<InstallmentView> installments = loanFacade.getInstallmentsByLoanIds(
                disbursedLoans.stream().map(LoanView::id).toList()
        );

        int totalLoans = disbursedLoans.size();
        int activeLoans = 0;
        int paidOffLoans = 0;
        int delinquentLoans = 0;

        for (LoanView loan : disbursedLoans) {
            if (loan.status() == LoanStatus.PAID_OFF) {
                paidOffLoans++;
            } else if (loan.status() == LoanStatus.DELINQUENT) {
                activeLoans++;
                delinquentLoans++;
            } else if (loan.status() == LoanStatus.ACTIVE) {
                activeLoans++;
            }
        }

        int totalInstallmentsPaid = 0;
        int onTimeInstallmentsPaid = 0;
        int lateInstallmentsPaid = 0;
        int activeOverdueInstallments = 0;
        int maxActiveOverdueDays = 0;

        for (InstallmentView inst : installments) {
            if (inst.status() == InstallmentStatus.PAID) {
                totalInstallmentsPaid++;
                if (inst.paidLate()) {
                    lateInstallmentsPaid++;
                } else {
                    onTimeInstallmentsPaid++;
                }
                continue;
            }

            LoanView parentLoan = loanById.get(inst.loanId());
            int graceDays = parentLoan == null ? 0 : parentLoan.graceDays();
            LocalDate graceDeadline = inst.dueDate().plusDays(graceDays);
            boolean overdue = inst.status() == InstallmentStatus.OVERDUE || today.isAfter(graceDeadline);
            if (overdue) {
                activeOverdueInstallments++;
                int overdueDays = (int) Math.max(0L, ChronoUnit.DAYS.between(inst.dueDate(), today));
                if (overdueDays > maxActiveOverdueDays) {
                    maxActiveOverdueDays = overdueDays;
                }
            }
        }

        int activeLenderBlocks = Math.toIntExact(lenderFacade.countActiveBlocksForBorrower(targetUserId));

        CreditMetricsInput metrics = new CreditMetricsInput(
                totalLoans,
                activeLoans,
                paidOffLoans,
                delinquentLoans,
                totalInstallmentsPaid,
                onTimeInstallmentsPaid,
                lateInstallmentsPaid,
                activeOverdueInstallments,
                maxActiveOverdueDays,
                activeLenderBlocks
        );

        ScoreBreakdown breakdown = scoreCalculator.calculate(metrics);
        BcraReportView bcraReport = resolveBcraReport(identity, now);

        return new CreditProfileView(
                identity.userId(),
                identity.fullName(),
                breakdown.finalScore(),
                breakdown.riskBand(),
                breakdown.baseScore(),
                breakdown.onTimeInstallmentsBonus(),
                breakdown.paidOffLoansBonus(),
                breakdown.lateInstallmentsPenalty(),
                breakdown.activeOverduePenalty(),
                breakdown.activeLenderBlocksPenalty(),
                totalLoans,
                activeLoans,
                paidOffLoans,
                delinquentLoans,
                totalInstallmentsPaid,
                onTimeInstallmentsPaid,
                lateInstallmentsPaid,
                breakdown.onTimePaymentRatio(),
                activeOverdueInstallments,
                maxActiveOverdueDays,
                activeLenderBlocks,
                bcraReport,
                now
        );
    }

    private BcraReportView resolveBcraReport(IdentityProfileView identity, Instant now) {
        Optional<BcraCreditReport> latest = bcraRepository.findTopByUserIdOrderByFetchedAtDesc(identity.userId());
        if (latest.isPresent() && latest.get().isFreshAt(now)) {
            return latest.get().toView(true);
        }

        String cuitCuil = extractCuitCuil(identity);
        if (cuitCuil == null) {
            return new BcraReportView(
                    null,
                    null,
                    null,
                    null,
                    0,
                    0,
                    BcraFetchStatus.NOT_FOUND,
                    "Borrower does not have a registered CUIT/CUIL for BCRA lookup",
                    false,
                    null,
                    null
            );
        }

        if (!properties.integrations().bcra().enabled()) {
            return new BcraReportView(
                    null,
                    cuitCuil,
                    null,
                    null,
                    0,
                    0,
                    BcraFetchStatus.UNAVAILABLE,
                    "BCRA external integration is disabled",
                    false,
                    now,
                    now
            );
        }

        BcraFetchResult fetchResult;
        try {
            fetchResult = bcraClientPort.fetchByCuitCuil(cuitCuil);
            if (fetchResult == null || fetchResult.status() == null) {
                fetchResult = BcraFetchResult.unavailable("BCRA provider returned an empty response");
            }
        } catch (Exception ex) {
            log.warn("BCRA lookup failed gracefully for user {}: {}", identity.userId(), ex.getMessage());
            fetchResult = BcraFetchResult.unavailable("BCRA external service unavailable: " + ex.getMessage());
        }

        int ttlHours = properties.integrations().bcra().cacheTtlHours();
        Instant expiresAt = now.plus(Duration.ofHours(ttlHours));

        BcraCreditReport persisted = bcraRepository.save(new BcraCreditReport(
                UUID.randomUUID(),
                identity.userId(),
                cuitCuil,
                fetchResult.worstSituation(),
                fetchResult.totalDebtThousands(),
                fetchResult.bouncedChecksCount(),
                fetchResult.entitiesCount(),
                fetchResult.rawPayloadJson(),
                fetchResult.status(),
                fetchResult.errorMessage(),
                now,
                expiresAt
        ));

        return persisted.toView(false);
    }

    private static String extractCuitCuil(IdentityProfileView identity) {
        if ((identity.documentType() == DocumentType.CUIT || identity.documentType() == DocumentType.CUIL)
                && identity.documentNumber() != null
                && !identity.documentNumber().isBlank()) {
            String trimmed = identity.documentNumber().trim();
            return trimmed.length() <= 20 ? trimmed : trimmed.substring(0, 20);
        }
        return null;
    }

    private static boolean isDisbursedLoan(LoanView loan) {
        return loan.status() == LoanStatus.ACTIVE
                || loan.status() == LoanStatus.DELINQUENT
                || loan.status() == LoanStatus.PAID_OFF;
    }
}
