package com.presty.payment.application;

import com.presty.identity.AuthenticatedUser;
import com.presty.ledger.LedgerEntryCommand;
import com.presty.ledger.LedgerEntryType;
import com.presty.ledger.LedgerEntryView;
import com.presty.ledger.LedgerFacade;
import com.presty.lender.LenderFacade;
import com.presty.lender.LenderSummary;
import com.presty.loan.InstallmentView;
import com.presty.loan.LoanFacade;
import com.presty.loan.LoanView;
import com.presty.payment.PaymentAllocationView;
import com.presty.payment.PaymentMethod;
import com.presty.payment.PaymentStatus;
import com.presty.payment.PaymentView;
import com.presty.payment.ReceiptAnalysisView;
import com.presty.payment.domain.Payment;
import com.presty.payment.domain.PaymentAllocation;
import com.presty.payment.domain.PaymentReceiptAnalysis;
import com.presty.payment.domain.engine.AllocationSlice;
import com.presty.payment.domain.engine.OpenInstallmentSnapshot;
import com.presty.payment.domain.engine.OverpaymentException;
import com.presty.payment.domain.engine.PaymentWaterfallEngine;
import com.presty.payment.domain.engine.WaterfallAllocationPlan;
import com.presty.payment.persistence.PaymentAllocationRepository;
import com.presty.payment.persistence.PaymentReceiptAnalysisRepository;
import com.presty.payment.persistence.PaymentRepository;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class PaymentService {

    private final PaymentRepository paymentRepository;
    private final PaymentAllocationRepository allocationRepository;
    private final PaymentReceiptAnalysisRepository receiptAnalysisRepository;
    private final PaymentWaterfallEngine waterfallEngine;
    private final LoanFacade loanFacade;
    private final LenderFacade lenderFacade;
    private final LedgerFacade ledgerFacade;
    private final IdempotencyService idempotencyService;
    private final PrestyProperties properties;
    private final BusinessClock clock;

    public PaymentService(
            PaymentRepository paymentRepository,
            PaymentAllocationRepository allocationRepository,
            PaymentReceiptAnalysisRepository receiptAnalysisRepository,
            PaymentWaterfallEngine waterfallEngine,
            LoanFacade loanFacade,
            LenderFacade lenderFacade,
            LedgerFacade ledgerFacade,
            IdempotencyService idempotencyService,
            PrestyProperties properties,
            BusinessClock clock
    ) {
        this.paymentRepository = paymentRepository;
        this.allocationRepository = allocationRepository;
        this.receiptAnalysisRepository = receiptAnalysisRepository;
        this.waterfallEngine = waterfallEngine;
        this.loanFacade = loanFacade;
        this.lenderFacade = lenderFacade;
        this.ledgerFacade = ledgerFacade;
        this.idempotencyService = idempotencyService;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional
    public PaymentView reportPayment(
            UUID loanId,
            UUID borrowerUserId,
            BigDecimal amount,
            PaymentMethod method,
            String referenceCode,
            String receiptFileKey,
            LocalDate paymentDate
    ) {
        LoanView loan = loanFacade.getLoanById(loanId);
        if (!loan.borrowerUserId().equals(borrowerUserId)) {
            throw new ForbiddenOperationException("LOAN_ACCESS_DENIED", "Only the loan borrower can report a payment");
        }
        if (!loan.isOpenForPayments()) {
            throw new BusinessRuleException("LOAN_NOT_OPEN_FOR_PAYMENTS", "Loan is currently " + loan.status().name());
        }

        Instant now = clock.now();
        Payment payment = Payment.createReported(
                UUID.randomUUID(),
                loanId,
                amount,
                method,
                trimOrNull(referenceCode),
                trimOrNull(receiptFileKey),
                paymentDate != null ? paymentDate : clock.today(),
                borrowerUserId,
                now
        );
        paymentRepository.save(payment);

        // Queue async OCR assistant record strictly outside financial locks; never auto-confirms payment.
        if (payment.getReceiptFileKey() != null || properties.integrations().ocr().enabled()) {
            receiptAnalysisRepository.save(
                    PaymentReceiptAnalysis.createPending(UUID.randomUUID(), payment.getId(), now)
            );
        }

        return payment.toView(List.of());
    }

    @Transactional
    public IdempotencyResult<PaymentView> recordDirectPayment(
            UUID loanId,
            UUID lenderUserId,
            String idempotencyKey,
            BigDecimal amount,
            PaymentMethod method,
            String referenceCode,
            String receiptFileKey,
            LocalDate paymentDate
    ) {
        LocalDate effectiveDate = paymentDate != null ? paymentDate : clock.today();
        Map<String, Object> payload = Map.of(
                "loanId", loanId,
                "amount", MoneyUtils.scaleMoney(amount),
                "method", method.name(),
                "paymentDate", effectiveDate.toString(),
                "referenceCode", referenceCode == null ? "" : referenceCode.trim()
        );
        String endpoint = "POST /api/v1/loans/" + loanId + "/payments";

        return idempotencyService.execute(
                idempotencyKey,
                lenderUserId,
                endpoint,
                payload,
                201,
                PaymentView.class,
                () -> {
                    LenderSummary lender = requireOperationalLender(lenderUserId);
                    LoanView lockedLoan = loanFacade.lockLoanForUpdate(loanId);
                    ensureOwnsLoan(lockedLoan, lender);

                    Instant now = clock.now();
                    Payment payment = Payment.createReported(
                            UUID.randomUUID(),
                            loanId,
                            amount,
                            method,
                            trimOrNull(referenceCode),
                            trimOrNull(receiptFileKey),
                            effectiveDate,
                            lenderUserId,
                            now
                    );
                    paymentRepository.saveAndFlush(payment);

                    return confirmUnderLock(payment, lockedLoan, lenderUserId);
                }
        );
    }

    @Transactional
    public IdempotencyResult<PaymentView> confirmPayment(
            UUID paymentId,
            UUID lenderUserId,
            String idempotencyKey
    ) {
        String endpoint = "POST /api/v1/payments/" + paymentId + "/confirm";
        return idempotencyService.execute(
                idempotencyKey,
                lenderUserId,
                endpoint,
                Map.of("paymentId", paymentId),
                200,
                PaymentView.class,
                () -> {
                    LenderSummary lender = requireOperationalLender(lenderUserId);
                    Payment payment = getPaymentOrThrow(paymentId);
                    LoanView lockedLoan = loanFacade.lockLoanForUpdate(payment.getLoanId());
                    ensureOwnsLoan(lockedLoan, lender);

                    if (payment.getStatus() != PaymentStatus.PENDING_VERIFICATION) {
                        throw new BusinessRuleException(
                                "INVALID_PAYMENT_STATE",
                                "Only PENDING_VERIFICATION payments can be confirmed"
                        );
                    }
                    return confirmUnderLock(payment, lockedLoan, lenderUserId);
                }
        );
    }

    @Transactional
    public PaymentView rejectPayment(UUID paymentId, UUID lenderUserId, String reason) {
        LenderSummary lender = requireOperationalLender(lenderUserId);
        Payment payment = getPaymentOrThrow(paymentId);
        LoanView loan = loanFacade.getLoanById(payment.getLoanId());
        ensureOwnsLoan(loan, lender);

        if (payment.getStatus() != PaymentStatus.PENDING_VERIFICATION) {
            throw new BusinessRuleException("INVALID_PAYMENT_STATE", "Only PENDING_VERIFICATION payments can be rejected");
        }

        payment.reject(reason.trim());
        paymentRepository.save(payment);
        return payment.toView(List.of());
    }

    @Transactional
    public IdempotencyResult<PaymentView> reversePayment(
            UUID paymentId,
            UUID lenderUserId,
            String idempotencyKey,
            String reason
    ) {
        String endpoint = "POST /api/v1/payments/" + paymentId + "/reverse";
        return idempotencyService.execute(
                idempotencyKey,
                lenderUserId,
                endpoint,
                Map.of("paymentId", paymentId, "reason", reason.trim()),
                200,
                PaymentView.class,
                () -> doReversePayment(paymentId, lenderUserId, reason.trim())
        );
    }

    @Transactional(readOnly = true)
    public ReceiptAnalysisView getReceiptAnalysis(UUID paymentId, AuthenticatedUser currentUser) {
        Payment payment = getPaymentOrThrow(paymentId);
        LoanView loan = loanFacade.getLoanById(payment.getLoanId());
        ensureCanViewLoan(loan, currentUser);

        return receiptAnalysisRepository.findByPaymentId(paymentId)
                .map(PaymentReceiptAnalysis::toView)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "RECEIPT_ANALYSIS_NOT_FOUND",
                        "No OCR receipt analysis found for payment: " + paymentId
                ));
    }

    private PaymentView confirmUnderLock(Payment payment, LoanView lockedLoan, UUID lenderUserId) {
        if (!lockedLoan.isOpenForPayments()) {
            throw new BusinessRuleException(
                    "LOAN_NOT_OPEN_FOR_PAYMENTS",
                    "Loan is currently " + lockedLoan.status().name()
            );
        }

        List<InstallmentView> openInstallments = loanFacade.getOpenInstallmentsForLoan(lockedLoan.id());
        List<OpenInstallmentSnapshot> snapshots = openInstallments.stream()
                .map(i -> new OpenInstallmentSnapshot(
                        i.id(),
                        i.installmentNumber(),
                        i.remainingLateFee(),
                        i.remainingInterest(),
                        i.remainingPrincipal()
                ))
                .toList();

        WaterfallAllocationPlan plan;
        try {
            plan = waterfallEngine.allocate(payment.getAmount(), snapshots);
        } catch (OverpaymentException ex) {
            throw new BusinessRuleException(
                    "OVERPAYMENT_NOT_ALLOWED",
                    ex.getMessage(),
                    Map.of(
                            "requestedAmount", ex.getRequestedAmount(),
                            "payoffBalance", ex.getExactPayoffBalance()
                    )
            );
        }

        Instant now = clock.now();
        List<PaymentAllocation> savedAllocations = new ArrayList<>();

        for (AllocationSlice slice : plan.allocations()) {
            PaymentAllocation allocation = new PaymentAllocation(
                    UUID.randomUUID(),
                    payment.getId(),
                    slice.installmentId(),
                    slice.lateFeeApplied(),
                    slice.interestApplied(),
                    slice.principalApplied(),
                    now
            );
            allocationRepository.save(allocation);
            savedAllocations.add(allocation);

            loanFacade.applyInstallmentPayment(
                    slice.installmentId(),
                    slice.lateFeeApplied(),
                    slice.interestApplied(),
                    slice.principalApplied(),
                    payment.getPaymentDate(),
                    lockedLoan.graceDays(),
                    now
            );

            if (MoneyUtils.isPositive(slice.lateFeeApplied())) {
                ledgerFacade.recordEntry(new LedgerEntryCommand(
                        lockedLoan.id(),
                        payment.getId(),
                        slice.installmentId(),
                        LedgerEntryType.PAYMENT_LATE_FEE,
                        slice.lateFeeApplied().negate(),
                        null,
                        "Payment allocated to installment #" + slice.installmentNumber() + " late fee",
                        lenderUserId
                ));
            }
            if (MoneyUtils.isPositive(slice.interestApplied())) {
                ledgerFacade.recordEntry(new LedgerEntryCommand(
                        lockedLoan.id(),
                        payment.getId(),
                        slice.installmentId(),
                        LedgerEntryType.PAYMENT_INTEREST,
                        slice.interestApplied().negate(),
                        null,
                        "Payment allocated to installment #" + slice.installmentNumber() + " interest",
                        lenderUserId
                ));
            }
            if (MoneyUtils.isPositive(slice.principalApplied())) {
                ledgerFacade.recordEntry(new LedgerEntryCommand(
                        lockedLoan.id(),
                        payment.getId(),
                        slice.installmentId(),
                        LedgerEntryType.PAYMENT_PRINCIPAL,
                        slice.principalApplied().negate(),
                        null,
                        "Payment allocated to installment #" + slice.installmentNumber() + " principal",
                        lenderUserId
                ));
            }
        }

        payment.confirm(lenderUserId, now);
        paymentRepository.saveAndFlush(payment);
        loanFacade.refreshLoanStatus(lockedLoan.id(), clock.today());

        List<PaymentAllocationView> allocationViews = savedAllocations.stream()
                .map(PaymentAllocation::toView)
                .toList();
        return payment.toView(allocationViews);
    }

    private PaymentView doReversePayment(UUID paymentId, UUID lenderUserId, String reason) {
        LenderSummary lender = requireOperationalLender(lenderUserId);
        Payment payment = getPaymentOrThrow(paymentId);
        LoanView lockedLoan = loanFacade.lockLoanForUpdate(payment.getLoanId());
        ensureOwnsLoan(lockedLoan, lender);

        if (payment.getStatus() != PaymentStatus.CONFIRMED) {
            throw new BusinessRuleException("INVALID_PAYMENT_STATE", "Only CONFIRMED payments can be reversed");
        }

        // Strict LIFO enforcement: only the most recently confirmed payment on this loan can be reversed.
        Payment latestConfirmed = paymentRepository
                .findTopByLoanIdAndStatusOrderByConfirmedAtDescIdDesc(lockedLoan.id(), PaymentStatus.CONFIRMED)
                .orElseThrow(() -> new BusinessRuleException("NO_CONFIRMED_PAYMENT", "No confirmed payment found to reverse"));

        if (!latestConfirmed.getId().equals(payment.getId())) {
            throw new BusinessRuleException(
                    "LIFO_REVERSAL_REQUIRED",
                    "Payments must be reversed in LIFO order; reverse the latest confirmed payment first",
                    Map.of("latestConfirmedPaymentId", latestConfirmed.getId())
            );
        }

        List<PaymentAllocation> allocations = allocationRepository.findByPaymentIdOrderByCreatedAtAscIdAsc(payment.getId());
        LocalDate today = clock.today();

        for (PaymentAllocation allocation : allocations) {
            loanFacade.reverseInstallmentPayment(
                    allocation.getInstallmentId(),
                    allocation.getLateFeeApplied(),
                    allocation.getInterestApplied(),
                    allocation.getPrincipalApplied(),
                    today,
                    lockedLoan.graceDays()
            );
        }

        // Record compensating ledger entries pointing 1:1 to original payment entries via reference_entry_id.
        List<LedgerEntryView> originalEntries = ledgerFacade.getEntriesForPayment(payment.getId());
        for (LedgerEntryView original : originalEntries) {
            LedgerEntryType reversalType = mapReversalType(original.entryType());
            if (reversalType != null) {
                ledgerFacade.recordEntry(new LedgerEntryCommand(
                        lockedLoan.id(),
                        payment.getId(),
                        original.installmentId(),
                        reversalType,
                        original.amount().negate(),
                        original.id(),
                        "LIFO payment reversal: " + reason,
                        lenderUserId
                ));
            }
        }

        payment.reverse(lenderUserId, reason, clock.now());
        paymentRepository.saveAndFlush(payment);
        loanFacade.refreshLoanStatus(lockedLoan.id(), today);

        return payment.toView(allocations.stream().map(PaymentAllocation::toView).toList());
    }

    private static LedgerEntryType mapReversalType(LedgerEntryType originalType) {
        return switch (originalType) {
            case PAYMENT_LATE_FEE -> LedgerEntryType.REVERSAL_LATE_FEE;
            case PAYMENT_INTEREST -> LedgerEntryType.REVERSAL_INTEREST;
            case PAYMENT_PRINCIPAL -> LedgerEntryType.REVERSAL_PRINCIPAL;
            default -> null;
        };
    }

    private Payment getPaymentOrThrow(UUID paymentId) {
        return paymentRepository.findById(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("PAYMENT_NOT_FOUND", "Payment not found: " + paymentId));
    }

    private LenderSummary requireOperationalLender(UUID lenderUserId) {
        LenderSummary lender = lenderFacade.getLenderByUserId(lenderUserId);
        if (!lender.isOperational()) {
            throw new ForbiddenOperationException("LENDER_NOT_APPROVED", "Lender account must be APPROVED and active");
        }
        return lender;
    }

    private void ensureOwnsLoan(LoanView loan, LenderSummary lender) {
        if (!loan.lenderId().equals(lender.id())) {
            throw new ForbiddenOperationException("LOAN_ACCESS_DENIED", "You do not own this loan");
        }
    }

    private void ensureCanViewLoan(LoanView loan, AuthenticatedUser currentUser) {
        if (currentUser.isAdmin() || loan.borrowerUserId().equals(currentUser.userId())) {
            return;
        }
        try {
            if (lenderFacade.getLenderByUserId(currentUser.userId()).id().equals(loan.lenderId())) {
                return;
            }
        } catch (ResourceNotFoundException ignored) {
            // Fall through
        }
        throw new ForbiddenOperationException("LOAN_ACCESS_DENIED", "You do not have access to this payment");
    }

    private static String trimOrNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
