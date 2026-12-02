package com.presty.loan.domain;

import com.presty.loan.LoanStatus;
import com.presty.loan.LoanView;
import com.presty.loan.domain.engine.AmortizationSchedule;
import com.presty.shared.money.MoneyUtils;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "loans")
public class Loan {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "lender_id", nullable = false, updatable = false)
    private UUID lenderId;

    @Column(name = "borrower_user_id", nullable = false, updatable = false)
    private UUID borrowerUserId;

    @Column(name = "loan_product_id")
    private UUID loanProductId;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency", length = 3, columnDefinition = "char(3)", nullable = false, updatable = false)
    private String currency;

    @Column(name = "principal_amount", precision = 18, scale = 4, nullable = false, updatable = false)
    private BigDecimal principalAmount;

    @Enumerated(EnumType.STRING)
    @Column(name = "interest_type", length = 30, nullable = false, updatable = false)
    private InterestType interestType;

    @Column(name = "monthly_interest_rate", precision = 8, scale = 6, nullable = false, updatable = false)
    private BigDecimal monthlyInterestRate;

    @Column(name = "effective_period_rate", precision = 8, scale = 6, nullable = false, updatable = false)
    private BigDecimal effectivePeriodRate;

    @Enumerated(EnumType.STRING)
    @Column(name = "frequency", length = 20, nullable = false, updatable = false)
    private PaymentFrequency frequency;

    @Column(name = "installment_count", nullable = false, updatable = false)
    private int installmentCount;

    @Column(name = "grace_days", nullable = false, updatable = false)
    private int graceDays;

    @Column(name = "daily_late_fee_rate", precision = 8, scale = 6, nullable = false, updatable = false)
    private BigDecimal dailyLateFeeRate;

    @Column(name = "total_interest_expected", precision = 18, scale = 4, nullable = false, updatable = false)
    private BigDecimal totalInterestExpected;

    @Column(name = "total_amount_expected", precision = 18, scale = 4, nullable = false, updatable = false)
    private BigDecimal totalAmountExpected;

    @Column(name = "first_due_date", nullable = false, updatable = false)
    private LocalDate firstDueDate;

    @Column(name = "disbursed_at")
    private Instant disbursedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 25, nullable = false)
    private LoanStatus status;

    @Column(name = "rejection_reason", columnDefinition = "TEXT")
    private String rejectionReason;

    @Column(name = "requested_by", nullable = false, updatable = false)
    private UUID requestedBy;

    @Column(name = "approved_by")
    private UUID approvedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Loan() {
    }

    public static Loan createFromFrozenSnapshot(
            UUID id,
            UUID lenderId,
            UUID borrowerUserId,
            String currency,
            AmortizationSchedule schedule,
            LocalDate firstDueDate,
            int graceDays,
            BigDecimal dailyLateFeeRate,
            LoanStatus initialStatus,
            UUID requestedBy,
            UUID approvedBy,
            Instant disbursedAt,
            Instant now
    ) {
        Loan loan = new Loan();
        loan.id = Objects.requireNonNull(id, "id must not be null");
        loan.lenderId = Objects.requireNonNull(lenderId, "lenderId must not be null");
        loan.borrowerUserId = Objects.requireNonNull(borrowerUserId, "borrowerUserId must not be null");
        loan.currency = Objects.requireNonNull(currency, "currency must not be null");
        loan.principalAmount = schedule.principalAmount();
        loan.interestType = schedule.interestType();
        loan.monthlyInterestRate = schedule.monthlyInterestRate();
        loan.effectivePeriodRate = schedule.effectivePeriodRate();
        loan.frequency = schedule.frequency();
        loan.installmentCount = schedule.installmentCount();
        loan.graceDays = graceDays;
        loan.dailyLateFeeRate = MoneyUtils.scaleRate(dailyLateFeeRate);
        loan.totalInterestExpected = schedule.totalInterestExpected();
        loan.totalAmountExpected = schedule.totalAmountExpected();
        loan.firstDueDate = Objects.requireNonNull(firstDueDate, "firstDueDate must not be null");
        loan.status = Objects.requireNonNull(initialStatus, "initialStatus must not be null");
        loan.requestedBy = Objects.requireNonNull(requestedBy, "requestedBy must not be null");
        loan.approvedBy = approvedBy;
        loan.disbursedAt = disbursedAt;
        loan.createdAt = Objects.requireNonNull(now, "now must not be null");
        loan.updatedAt = now;
        return loan;
    }

    public void approveAndDisburse(UUID lenderUserId, Instant now) {
        this.status = LoanStatus.ACTIVE;
        this.approvedBy = Objects.requireNonNull(lenderUserId, "lenderUserId must not be null");
        this.disbursedAt = now;
        this.rejectionReason = null;
        this.updatedAt = now;
    }

    public void reject(String reason, Instant now) {
        this.status = LoanStatus.REJECTED;
        this.rejectionReason = reason;
        this.updatedAt = now;
    }

    public void cancel(Instant now) {
        this.status = LoanStatus.CANCELLED;
        this.updatedAt = now;
    }

    public void updateStatus(LoanStatus newStatus, Instant now) {
        this.status = Objects.requireNonNull(newStatus, "newStatus must not be null");
        this.updatedAt = now;
    }

    public LoanView toView() {
        return new LoanView(
                id,
                lenderId,
                borrowerUserId,
                loanProductId,
                currency.trim(),
                MoneyUtils.scaleMoney(principalAmount),
                interestType.name(),
                monthlyInterestRate,
                effectivePeriodRate,
                frequency.name(),
                installmentCount,
                graceDays,
                dailyLateFeeRate,
                MoneyUtils.scaleMoney(totalInterestExpected),
                MoneyUtils.scaleMoney(totalAmountExpected),
                firstDueDate,
                disbursedAt,
                status,
                rejectionReason,
                requestedBy,
                approvedBy,
                createdAt,
                updatedAt
        );
    }

    public UUID getId() {
        return id;
    }

    public UUID getLenderId() {
        return lenderId;
    }

    public UUID getBorrowerUserId() {
        return borrowerUserId;
    }

    public BigDecimal getPrincipalAmount() {
        return principalAmount;
    }

    public InterestType getInterestType() {
        return interestType;
    }

    public BigDecimal getMonthlyInterestRate() {
        return monthlyInterestRate;
    }

    public BigDecimal getEffectivePeriodRate() {
        return effectivePeriodRate;
    }

    public PaymentFrequency getFrequency() {
        return frequency;
    }

    public int getInstallmentCount() {
        return installmentCount;
    }

    public int getGraceDays() {
        return graceDays;
    }

    public BigDecimal getDailyLateFeeRate() {
        return dailyLateFeeRate;
    }

    public BigDecimal getTotalInterestExpected() {
        return totalInterestExpected;
    }

    public BigDecimal getTotalAmountExpected() {
        return totalAmountExpected;
    }

    public LocalDate getFirstDueDate() {
        return firstDueDate;
    }

    public LoanStatus getStatus() {
        return status;
    }
}
