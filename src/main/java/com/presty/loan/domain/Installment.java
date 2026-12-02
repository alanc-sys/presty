package com.presty.loan.domain;

import com.presty.loan.InstallmentStatus;
import com.presty.loan.InstallmentView;
import com.presty.loan.domain.engine.ScheduledInstallment;
import com.presty.shared.error.BusinessRuleException;
import com.presty.shared.money.MoneyUtils;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "installments")
public class Installment {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "loan_id", nullable = false, updatable = false)
    private UUID loanId;

    @Column(name = "installment_number", nullable = false, updatable = false)
    private int installmentNumber;

    @Column(name = "due_date", nullable = false, updatable = false)
    private LocalDate dueDate;

    @Column(name = "principal_due", precision = 18, scale = 4, nullable = false, updatable = false)
    private BigDecimal principalDue;

    @Column(name = "interest_due", precision = 18, scale = 4, nullable = false, updatable = false)
    private BigDecimal interestDue;

    @Column(name = "late_fee_due", precision = 18, scale = 4, nullable = false)
    private BigDecimal lateFeeDue;

    @Column(name = "principal_paid", precision = 18, scale = 4, nullable = false)
    private BigDecimal principalPaid;

    @Column(name = "interest_paid", precision = 18, scale = 4, nullable = false)
    private BigDecimal interestPaid;

    @Column(name = "late_fee_paid", precision = 18, scale = 4, nullable = false)
    private BigDecimal lateFeePaid;

    @Column(name = "late_fee_waived", precision = 18, scale = 4, nullable = false)
    private BigDecimal lateFeeWaived;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 20, nullable = false)
    private InstallmentStatus status;

    @Column(name = "paid_at")
    private Instant paidAt;

    @Column(name = "paid_late", nullable = false)
    private boolean paidLate;

    protected Installment() {
    }

    public static Installment fromScheduled(UUID id, UUID loanId, ScheduledInstallment scheduled) {
        Installment inst = new Installment();
        inst.id = Objects.requireNonNull(id, "id must not be null");
        inst.loanId = Objects.requireNonNull(loanId, "loanId must not be null");
        inst.installmentNumber = scheduled.installmentNumber();
        inst.dueDate = scheduled.dueDate();
        inst.principalDue = scheduled.principalDue();
        inst.interestDue = scheduled.interestDue();
        inst.lateFeeDue = MoneyUtils.ZERO;
        inst.principalPaid = MoneyUtils.ZERO;
        inst.interestPaid = MoneyUtils.ZERO;
        inst.lateFeePaid = MoneyUtils.ZERO;
        inst.lateFeeWaived = MoneyUtils.ZERO;
        inst.status = InstallmentStatus.PENDING;
        inst.paidLate = false;
        return inst;
    }

    public void applyPayment(
            BigDecimal lateFeeApplied,
            BigDecimal interestApplied,
            BigDecimal principalApplied,
            LocalDate paymentDate,
            int graceDays,
            Instant paidAt
    ) {
        this.lateFeePaid = MoneyUtils.scaleMoney(this.lateFeePaid.add(lateFeeApplied));
        this.interestPaid = MoneyUtils.scaleMoney(this.interestPaid.add(interestApplied));
        this.principalPaid = MoneyUtils.scaleMoney(this.principalPaid.add(principalApplied));

        if (isFullySettled()) {
            this.status = InstallmentStatus.PAID;
            this.paidAt = paidAt;
            this.paidLate = paymentDate.isAfter(this.dueDate.plusDays(graceDays));
        } else if (hasAnyPayment() && this.status != InstallmentStatus.OVERDUE) {
            this.status = InstallmentStatus.PARTIAL;
        }
    }

    public void reversePayment(
            BigDecimal lateFeeReversed,
            BigDecimal interestReversed,
            BigDecimal principalReversed,
            LocalDate today,
            int graceDays
    ) {
        this.lateFeePaid = MoneyUtils.scaleMoney(this.lateFeePaid.subtract(lateFeeReversed));
        this.interestPaid = MoneyUtils.scaleMoney(this.interestPaid.subtract(interestReversed));
        this.principalPaid = MoneyUtils.scaleMoney(this.principalPaid.subtract(principalReversed));

        if (MoneyUtils.isNegative(this.lateFeePaid)
                || MoneyUtils.isNegative(this.interestPaid)
                || MoneyUtils.isNegative(this.principalPaid)) {
            throw new BusinessRuleException("INVALID_REVERSAL_AMOUNT", "Reversal exceeds paid amounts on installment");
        }

        recalculateOpenStatus(today, graceDays);
    }

    public void accrueLateFee(BigDecimal amount) {
        this.lateFeeDue = MoneyUtils.scaleMoney(this.lateFeeDue.add(amount));
        this.status = InstallmentStatus.OVERDUE;
    }

    public BigDecimal waiveLateFee(BigDecimal requestedAmount, LocalDate today, int graceDays) {
        BigDecimal remainingLateFee = MoneyUtils.scaleMoney(
                this.lateFeeDue.subtract(this.lateFeePaid).subtract(this.lateFeeWaived)
        );
        if (!MoneyUtils.isPositive(remainingLateFee)) {
            throw new BusinessRuleException("NO_LATE_FEE_TO_WAIVE", "Installment has no unpaid late fee to waive");
        }
        if (requestedAmount.compareTo(remainingLateFee) > 0) {
            throw new BusinessRuleException(
                    "WAIVER_EXCEEDS_LATE_FEE",
                    "Requested waiver exceeds remaining unpaid late fee (" + remainingLateFee + ")"
            );
        }

        BigDecimal waived = MoneyUtils.scaleMoney(requestedAmount);
        this.lateFeeWaived = MoneyUtils.scaleMoney(this.lateFeeWaived.add(waived));

        if (isFullySettled()) {
            this.status = InstallmentStatus.PAID;
            if (this.paidAt == null) {
                this.paidAt = Instant.now();
            }
        } else {
            recalculateOpenStatus(today, graceDays);
        }
        return waived;
    }

    public void recalculateOpenStatus(LocalDate today, int graceDays) {
        if (isFullySettled()) {
            this.status = InstallmentStatus.PAID;
            return;
        }
        this.paidAt = null;
        this.paidLate = false;
        if (today.isAfter(this.dueDate.plusDays(graceDays))) {
            this.status = InstallmentStatus.OVERDUE;
        } else if (hasAnyPayment()) {
            this.status = InstallmentStatus.PARTIAL;
        } else {
            this.status = InstallmentStatus.PENDING;
        }
    }

    public boolean isFullySettled() {
        BigDecimal remPrincipal = principalDue.subtract(principalPaid);
        BigDecimal remInterest = interestDue.subtract(interestPaid);
        BigDecimal remLateFee = lateFeeDue.subtract(lateFeePaid).subtract(lateFeeWaived);
        return MoneyUtils.isZero(remPrincipal) && MoneyUtils.isZero(remInterest) && MoneyUtils.isZero(remLateFee);
    }

    private boolean hasAnyPayment() {
        return MoneyUtils.isPositive(principalPaid)
                || MoneyUtils.isPositive(interestPaid)
                || MoneyUtils.isPositive(lateFeePaid);
    }

    public InstallmentView toView() {
        return new InstallmentView(
                id,
                loanId,
                installmentNumber,
                dueDate,
                MoneyUtils.scaleMoney(principalDue),
                MoneyUtils.scaleMoney(interestDue),
                MoneyUtils.scaleMoney(lateFeeDue),
                MoneyUtils.scaleMoney(principalPaid),
                MoneyUtils.scaleMoney(interestPaid),
                MoneyUtils.scaleMoney(lateFeePaid),
                MoneyUtils.scaleMoney(lateFeeWaived),
                status,
                paidAt,
                paidLate
        );
    }

    public UUID getId() {
        return id;
    }

    public UUID getLoanId() {
        return loanId;
    }

    public int getInstallmentNumber() {
        return installmentNumber;
    }

    public LocalDate getDueDate() {
        return dueDate;
    }

    public InstallmentStatus getStatus() {
        return status;
    }
}
