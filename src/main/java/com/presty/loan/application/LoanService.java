package com.presty.loan.application;

import com.presty.identity.AuthenticatedUser;
import com.presty.identity.IdentityFacade;
import com.presty.identity.UserSummary;
import com.presty.ledger.LedgerEntryCommand;
import com.presty.ledger.LedgerEntryType;
import com.presty.ledger.LedgerEntryView;
import com.presty.ledger.LedgerFacade;
import com.presty.lender.LenderBorrowerView;
import com.presty.lender.LenderFacade;
import com.presty.lender.LenderSettingsView;
import com.presty.lender.LenderSummary;
import com.presty.lender.LendingFrequency;
import com.presty.loan.InstallmentView;
import com.presty.loan.LoanSimulationView;
import com.presty.loan.LoanStatus;
import com.presty.loan.LoanView;
import com.presty.loan.domain.Installment;
import com.presty.loan.domain.InterestType;
import com.presty.loan.domain.Loan;
import com.presty.loan.domain.PaymentFrequency;
import com.presty.loan.domain.engine.AmortizationSchedule;
import com.presty.loan.domain.engine.LoanScheduleCalculator;
import com.presty.loan.domain.engine.ScheduleRequest;
import com.presty.loan.persistence.InstallmentRepository;
import com.presty.loan.persistence.LoanRepository;
import com.presty.shared.config.PrestyProperties;
import com.presty.shared.error.BusinessRuleException;
import com.presty.shared.error.ForbiddenOperationException;
import com.presty.shared.error.ResourceNotFoundException;
import com.presty.shared.idempotency.IdempotencyResult;
import com.presty.shared.idempotency.IdempotencyService;
import com.presty.shared.money.MoneyUtils;
import com.presty.shared.time.BusinessClock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class LoanService {

    private static final List<LoanStatus> ACTIVE_EXPOSURE_STATUSES = List.of(LoanStatus.ACTIVE, LoanStatus.DELINQUENT);

    private final LoanRepository loanRepository;
    private final InstallmentRepository installmentRepository;
    private final LoanScheduleCalculator scheduleCalculator;
    private final IdentityFacade identityFacade;
    private final LenderFacade lenderFacade;
    private final LedgerFacade ledgerFacade;
    private final IdempotencyService idempotencyService;
    private final PrestyProperties properties;
    private final BusinessClock clock;

    public LoanService(
            LoanRepository loanRepository,
            InstallmentRepository installmentRepository,
            LoanScheduleCalculator scheduleCalculator,
            IdentityFacade identityFacade,
            LenderFacade lenderFacade,
            LedgerFacade ledgerFacade,
            IdempotencyService idempotencyService,
            PrestyProperties properties,
            BusinessClock clock
    ) {
        this.loanRepository = loanRepository;
        this.installmentRepository = installmentRepository;
        this.scheduleCalculator = scheduleCalculator;
        this.identityFacade = identityFacade;
        this.lenderFacade = lenderFacade;
        this.ledgerFacade = ledgerFacade;
        this.idempotencyService = idempotencyService;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public LoanSimulationView simulate(
            UUID lenderId,
            BigDecimal principalAmount,
            PaymentFrequency frequency,
            int installmentCount,
            LocalDate firstDueDate
    ) {
        LenderSummary lender = requireOperationalLender(lenderId);
        LenderSettingsView settings = lenderFacade.getSettingsByLenderId(lender.id());
        validateAgainstLenderSettings(settings, principalAmount, frequency, installmentCount, firstDueDate);

        AmortizationSchedule schedule = calculateFromSettings(
                settings,
                principalAmount,
                frequency,
                installmentCount,
                firstDueDate
        );

        return new LoanSimulationView(
                lender.id(),
                properties.currency(),
                schedule.principalAmount(),
                schedule.interestType().name(),
                schedule.monthlyInterestRate(),
                schedule.effectivePeriodRate(),
                schedule.frequency().name(),
                schedule.installmentCount(),
                settings.defaultGraceDays(),
                settings.defaultDailyLateFeeRate(),
                firstDueDate,
                schedule.totalInterestExpected(),
                schedule.totalAmountExpected(),
                schedule.installments().stream()
                        .map(i -> new LoanSimulationView.SimulatedInstallment(
                                i.installmentNumber(),
                                i.dueDate(),
                                i.principalDue(),
                                i.interestDue(),
                                i.totalDue(),
                                i.remainingPrincipalAfter()
                        ))
                        .toList()
        );
    }

    @Transactional
    public LoanView requestLoan(
            UUID borrowerUserId,
            UUID lenderId,
            BigDecimal principalAmount,
            PaymentFrequency frequency,
            int installmentCount,
            LocalDate firstDueDate
    ) {
        LenderSummary lender = requireOperationalLender(lenderId);
        if (lender.userId().equals(borrowerUserId)) {
            throw new BusinessRuleException("SELF_LOAN_NOT_ALLOWED", "Lender cannot request a loan from themselves");
        }

        requireEligibleBorrowerRelationship(lender.id(), borrowerUserId, principalAmount);

        LenderSettingsView settings = lenderFacade.getSettingsByLenderId(lender.id());
        validateAgainstLenderSettings(settings, principalAmount, frequency, installmentCount, firstDueDate);

        AmortizationSchedule schedule = calculateFromSettings(
                settings,
                principalAmount,
                frequency,
                installmentCount,
                firstDueDate
        );

        Loan loan = Loan.createFromFrozenSnapshot(
                UUID.randomUUID(),
                lender.id(),
                borrowerUserId,
                properties.currency(),
                schedule,
                firstDueDate,
                settings.defaultGraceDays(),
                settings.defaultDailyLateFeeRate(),
                LoanStatus.PENDING_APPROVAL,
                borrowerUserId,
                null,
                null,
                clock.now()
        );
        loanRepository.save(loan);
        return loan.toView();
    }

    @Transactional
    public IdempotencyResult<LoanView> approveLoan(
            UUID loanId,
            UUID lenderUserId,
            String idempotencyKey
    ) {
        String endpoint = "POST /api/v1/loans/" + loanId + "/approve";
        return idempotencyService.execute(
                idempotencyKey,
                lenderUserId,
                endpoint,
                Map.of("loanId", loanId),
                200,
                LoanView.class,
                () -> doApproveLoan(loanId, lenderUserId)
        );
    }

    @Transactional
    public IdempotencyResult<LoanView> createDirectLoan(
            UUID lenderUserId,
            String idempotencyKey,
            UUID borrowerUserId,
            BigDecimal principalAmount,
            InterestType interestTypeOverride,
            BigDecimal monthlyRateOverride,
            PaymentFrequency frequency,
            int installmentCount,
            LocalDate firstDueDate,
            Integer graceDaysOverride,
            BigDecimal dailyLateFeeRateOverride
    ) {
        Map<String, Object> payload = Map.of(
                "borrowerUserId", borrowerUserId,
                "principalAmount", MoneyUtils.scaleMoney(principalAmount),
                "frequency", frequency.name(),
                "installmentCount", installmentCount,
                "firstDueDate", firstDueDate.toString()
        );
        return idempotencyService.execute(
                idempotencyKey,
                lenderUserId,
                "POST /api/v1/loans",
                payload,
                201,
                LoanView.class,
                () -> doCreateDirectLoan(
                        lenderUserId,
                        borrowerUserId,
                        principalAmount,
                        interestTypeOverride,
                        monthlyRateOverride,
                        frequency,
                        installmentCount,
                        firstDueDate,
                        graceDaysOverride,
                        dailyLateFeeRateOverride
                )
        );
    }

    @Transactional
    public LoanView rejectLoan(UUID loanId, UUID lenderUserId, String reason) {
        LenderSummary lender = requireOperationalLenderForUser(lenderUserId);
        Loan loan = lockLoanEntityOrThrow(loanId);
        if (!loan.getLenderId().equals(lender.id())) {
            throw new ForbiddenOperationException("LOAN_ACCESS_DENIED", "You do not own this loan");
        }
        if (loan.getStatus() != LoanStatus.PENDING_APPROVAL) {
            throw new BusinessRuleException("INVALID_LOAN_STATE", "Only PENDING_APPROVAL loans can be rejected");
        }
        loan.reject(reason == null || reason.isBlank() ? null : reason.trim(), clock.now());
        loanRepository.save(loan);
        return loan.toView();
    }

    @Transactional
    public LoanView cancelLoan(UUID loanId, AuthenticatedUser currentUser) {
        Loan loan = lockLoanEntityOrThrow(loanId);
        ensureCanAccessLoan(loan, currentUser);
        if (loan.getStatus() != LoanStatus.PENDING_APPROVAL) {
            throw new BusinessRuleException("INVALID_LOAN_STATE", "Only PENDING_APPROVAL loans can be cancelled");
        }
        loan.cancel(clock.now());
        loanRepository.save(loan);
        return loan.toView();
    }

    @Transactional(readOnly = true)
    public List<LoanView> listLoans(AuthenticatedUser currentUser, String scope) {
        if ("lender".equalsIgnoreCase(scope) || (scope == null && currentUser.isLender())) {
            try {
                LenderSummary lender = lenderFacade.getLenderByUserId(currentUser.userId());
                return loanRepository.findByLenderIdOrderByCreatedAtDesc(lender.id())
                        .stream()
                        .map(Loan::toView)
                        .toList();
            } catch (ResourceNotFoundException ex) {
                if ("lender".equalsIgnoreCase(scope)) {
                    throw ex;
                }
            }
        }
        return loanRepository.findByBorrowerUserIdOrderByCreatedAtDesc(currentUser.userId())
                .stream()
                .map(Loan::toView)
                .toList();
    }

    @Transactional(readOnly = true)
    public LoanView getLoan(UUID loanId, AuthenticatedUser currentUser) {
        Loan loan = getLoanEntityOrThrow(loanId);
        ensureCanAccessLoan(loan, currentUser);
        return loan.toView();
    }

    @Transactional(readOnly = true)
    public List<InstallmentView> getInstallments(UUID loanId, AuthenticatedUser currentUser) {
        Loan loan = getLoanEntityOrThrow(loanId);
        ensureCanAccessLoan(loan, currentUser);
        return installmentRepository.findByLoanIdOrderByInstallmentNumberAsc(loanId)
                .stream()
                .map(Installment::toView)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<LedgerEntryView> getLedger(UUID loanId, AuthenticatedUser currentUser) {
        Loan loan = getLoanEntityOrThrow(loanId);
        ensureCanAccessLoan(loan, currentUser);
        return ledgerFacade.getEntriesForLoan(loanId);
    }

    private LoanView doApproveLoan(UUID loanId, UUID lenderUserId) {
        LenderSummary lender = requireOperationalLenderForUser(lenderUserId);
        Loan loan = lockLoanEntityOrThrow(loanId);

        if (!loan.getLenderId().equals(lender.id())) {
            throw new ForbiddenOperationException("LOAN_ACCESS_DENIED", "You do not own this loan");
        }
        if (loan.getStatus() != LoanStatus.PENDING_APPROVAL) {
            throw new BusinessRuleException("INVALID_LOAN_STATE", "Only PENDING_APPROVAL loans can be approved");
        }

        requireEligibleBorrowerRelationship(lender.id(), loan.getBorrowerUserId(), loan.getPrincipalAmount());

        // Generate installments strictly from the frozen loan snapshot (never re-reading lender_settings)
        AmortizationSchedule schedule = scheduleCalculator.calculate(new ScheduleRequest(
                loan.getPrincipalAmount(),
                loan.getInterestType(),
                loan.getMonthlyInterestRate(),
                loan.getFrequency(),
                loan.getInstallmentCount(),
                loan.getFirstDueDate()
        ));

        Instant now = clock.now();
        loan.approveAndDisburse(lenderUserId, now);
        loanRepository.save(loan);

        persistInstallmentsAndDisbursementLedger(loan, schedule, lenderUserId);
        return loan.toView();
    }

    private LoanView doCreateDirectLoan(
            UUID lenderUserId,
            UUID borrowerUserId,
            BigDecimal principalAmount,
            InterestType interestTypeOverride,
            BigDecimal monthlyRateOverride,
            PaymentFrequency frequency,
            int installmentCount,
            LocalDate firstDueDate,
            Integer graceDaysOverride,
            BigDecimal dailyLateFeeRateOverride
    ) {
        LenderSummary lender = requireOperationalLenderForUser(lenderUserId);
        if (lender.userId().equals(borrowerUserId)) {
            throw new BusinessRuleException("SELF_LOAN_NOT_ALLOWED", "Lender cannot disburse a loan to themselves");
        }

        requireEligibleBorrowerRelationship(lender.id(), borrowerUserId, principalAmount);
        validateFirstDueDate(firstDueDate);

        LenderSettingsView settings = lenderFacade.getSettingsByLenderId(lender.id());
        InterestType interestType = interestTypeOverride != null
                ? interestTypeOverride
                : InterestType.valueOf(settings.defaultInterestType().name());
        BigDecimal monthlyRate = monthlyRateOverride != null
                ? monthlyRateOverride
                : settings.defaultMonthlyInterestRate();
        int graceDays = graceDaysOverride != null ? graceDaysOverride : settings.defaultGraceDays();
        BigDecimal dailyLateFeeRate = dailyLateFeeRateOverride != null
                ? dailyLateFeeRateOverride
                : settings.defaultDailyLateFeeRate();

        if (graceDays < 0 || MoneyUtils.isNegative(dailyLateFeeRate) || MoneyUtils.isNegative(monthlyRate)) {
            throw new BusinessRuleException("INVALID_LOAN_TERMS", "Rates and grace days must be non-negative");
        }

        AmortizationSchedule schedule = scheduleCalculator.calculate(new ScheduleRequest(
                principalAmount,
                interestType,
                monthlyRate,
                frequency,
                installmentCount,
                firstDueDate
        ));

        Instant now = clock.now();
        Loan loan = Loan.createFromFrozenSnapshot(
                UUID.randomUUID(),
                lender.id(),
                borrowerUserId,
                properties.currency(),
                schedule,
                firstDueDate,
                graceDays,
                dailyLateFeeRate,
                LoanStatus.ACTIVE,
                lenderUserId,
                lenderUserId,
                now,
                now
        );
        loanRepository.saveAndFlush(loan);

        persistInstallmentsAndDisbursementLedger(loan, schedule, lenderUserId);
        return loan.toView();
    }

    private void persistInstallmentsAndDisbursementLedger(
            Loan loan,
            AmortizationSchedule schedule,
            UUID actorUserId
    ) {
        List<Installment> installments = schedule.installments().stream()
                .map(s -> Installment.fromScheduled(UUID.randomUUID(), loan.getId(), s))
                .toList();
        installmentRepository.saveAll(installments);

        ledgerFacade.recordEntry(new LedgerEntryCommand(
                loan.getId(),
                null,
                null,
                LedgerEntryType.DISBURSEMENT,
                schedule.principalAmount(),
                null,
                "Loan principal disbursed",
                actorUserId
        ));

        if (MoneyUtils.isPositive(schedule.totalInterestExpected())) {
            ledgerFacade.recordEntry(new LedgerEntryCommand(
                    loan.getId(),
                    null,
                    null,
                    LedgerEntryType.INTEREST_SCHEDULED,
                    schedule.totalInterestExpected(),
                    null,
                    "Scheduled loan interest (" + schedule.interestType().name() + ")",
                    actorUserId
            ));
        }
    }

    private AmortizationSchedule calculateFromSettings(
            LenderSettingsView settings,
            BigDecimal principalAmount,
            PaymentFrequency frequency,
            int installmentCount,
            LocalDate firstDueDate
    ) {
        return scheduleCalculator.calculate(new ScheduleRequest(
                principalAmount,
                InterestType.valueOf(settings.defaultInterestType().name()),
                settings.defaultMonthlyInterestRate(),
                frequency,
                installmentCount,
                firstDueDate
        ));
    }

    private void validateAgainstLenderSettings(
            LenderSettingsView settings,
            BigDecimal principalAmount,
            PaymentFrequency frequency,
            int installmentCount,
            LocalDate firstDueDate
    ) {
        validateFirstDueDate(firstDueDate);

        if (principalAmount.compareTo(settings.minAmount()) < 0 || principalAmount.compareTo(settings.maxAmount()) > 0) {
            throw new BusinessRuleException(
                    "PRINCIPAL_OUT_OF_RANGE",
                    "Principal must be between " + settings.minAmount() + " and " + settings.maxAmount(),
                    Map.of("minAmount", settings.minAmount(), "maxAmount", settings.maxAmount())
            );
        }
        if (installmentCount < settings.minInstallments() || installmentCount > settings.maxInstallments()) {
            throw new BusinessRuleException(
                    "INSTALLMENTS_OUT_OF_RANGE",
                    "Installment count must be between " + settings.minInstallments() + " and " + settings.maxInstallments()
            );
        }
        LendingFrequency requestedFreq = LendingFrequency.valueOf(frequency.name());
        if (!settings.allowedFrequencies().contains(requestedFreq)) {
            throw new BusinessRuleException(
                    "FREQUENCY_NOT_ALLOWED",
                    "Frequency " + frequency.name() + " is not enabled by this lender"
            );
        }
    }

    private void validateFirstDueDate(LocalDate firstDueDate) {
        if (firstDueDate.isBefore(clock.today())) {
            throw new BusinessRuleException("INVALID_FIRST_DUE_DATE", "firstDueDate must not be in the past");
        }
    }

    private void requireEligibleBorrowerRelationship(UUID lenderId, UUID borrowerUserId, BigDecimal requestedPrincipal) {
        UserSummary borrower = identityFacade.getSummaryById(borrowerUserId);
        if (!borrower.isGloballyActive()) {
            throw new ForbiddenOperationException("BORROWER_ACCOUNT_NOT_ACTIVE", "Borrower global account is not ACTIVE");
        }

        LenderBorrowerView relationship = lenderFacade.findRelationship(lenderId, borrowerUserId)
                .orElseThrow(() -> new ForbiddenOperationException(
                        "BORROWER_NOT_VERIFIED_WITH_LENDER",
                        "Borrower must be verified (ACTIVE) with this lender before requesting a loan"
                ));

        if (!relationship.isActiveForBorrowing()) {
            throw new ForbiddenOperationException(
                    "BORROWER_NOT_VERIFIED_WITH_LENDER",
                    "Borrower relationship status with this lender is " + relationship.status().name()
            );
        }

        if (relationship.creditLimit() != null) {
            BigDecimal currentExposure = MoneyUtils.scaleMoney(
                    loanRepository.sumPrincipalByLenderAndBorrowerAndStatusIn(
                            lenderId,
                            borrowerUserId,
                            ACTIVE_EXPOSURE_STATUSES
                    )
            );
            BigDecimal projectedExposure = MoneyUtils.scaleMoney(currentExposure.add(requestedPrincipal));
            if (projectedExposure.compareTo(relationship.creditLimit()) > 0) {
                throw new BusinessRuleException(
                        "CREDIT_LIMIT_EXCEEDED",
                        "Requested loan exceeds assigned credit limit (" + relationship.creditLimit() + ")",
                        Map.of(
                                "creditLimit", relationship.creditLimit(),
                                "currentExposure", currentExposure,
                                "requestedPrincipal", MoneyUtils.scaleMoney(requestedPrincipal)
                        )
                );
            }
        }
    }

    private LenderSummary requireOperationalLender(UUID lenderId) {
        LenderSummary lender = lenderFacade.getLenderById(lenderId);
        if (!lender.isOperational()) {
            throw new BusinessRuleException("LENDER_NOT_OPERATIONAL", "Target lender is not approved and active");
        }
        return lender;
    }

    private LenderSummary requireOperationalLenderForUser(UUID lenderUserId) {
        LenderSummary lender = lenderFacade.getLenderByUserId(lenderUserId);
        if (!lender.isOperational()) {
            throw new ForbiddenOperationException("LENDER_NOT_APPROVED", "Lender account must be APPROVED and active");
        }
        return lender;
    }

    private void ensureCanAccessLoan(Loan loan, AuthenticatedUser currentUser) {
        if (currentUser.isAdmin() || loan.getBorrowerUserId().equals(currentUser.userId())) {
            return;
        }
        try {
            LenderSummary lender = lenderFacade.getLenderByUserId(currentUser.userId());
            if (lender.id().equals(loan.getLenderId())) {
                return;
            }
        } catch (ResourceNotFoundException ignored) {
            // Fall through to forbidden
        }
        throw new ForbiddenOperationException("LOAN_ACCESS_DENIED", "You do not have access to this loan");
    }

    private Loan getLoanEntityOrThrow(UUID loanId) {
        return loanRepository.findById(loanId)
                .orElseThrow(() -> new ResourceNotFoundException("LOAN_NOT_FOUND", "Loan not found: " + loanId));
    }

    private Loan lockLoanEntityOrThrow(UUID loanId) {
        return loanRepository.findByIdForUpdate(loanId)
                .orElseThrow(() -> new ResourceNotFoundException("LOAN_NOT_FOUND", "Loan not found: " + loanId));
    }
}
