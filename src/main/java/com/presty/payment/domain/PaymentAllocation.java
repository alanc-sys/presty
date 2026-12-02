package com.presty.payment.domain;

import com.presty.payment.PaymentAllocationView;
import com.presty.shared.money.MoneyUtils;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "payment_allocations")
public class PaymentAllocation {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "payment_id", nullable = false, updatable = false)
    private UUID paymentId;

    @Column(name = "installment_id", nullable = false, updatable = false)
    private UUID installmentId;

    @Column(name = "late_fee_applied", precision = 18, scale = 4, nullable = false, updatable = false)
    private BigDecimal lateFeeApplied;

    @Column(name = "interest_applied", precision = 18, scale = 4, nullable = false, updatable = false)
    private BigDecimal interestApplied;

    @Column(name = "principal_applied", precision = 18, scale = 4, nullable = false, updatable = false)
    private BigDecimal principalApplied;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected PaymentAllocation() {
    }

    public PaymentAllocation(
            UUID id,
            UUID paymentId,
            UUID installmentId,
            BigDecimal lateFeeApplied,
            BigDecimal interestApplied,
            BigDecimal principalApplied,
            Instant createdAt
    ) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.paymentId = Objects.requireNonNull(paymentId, "paymentId must not be null");
        this.installmentId = Objects.requireNonNull(installmentId, "installmentId must not be null");
        this.lateFeeApplied = MoneyUtils.scaleMoney(lateFeeApplied);
        this.interestApplied = MoneyUtils.scaleMoney(interestApplied);
        this.principalApplied = MoneyUtils.scaleMoney(principalApplied);
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt must not be null");
    }

    public PaymentAllocationView toView() {
        return new PaymentAllocationView(
                id,
                paymentId,
                installmentId,
                MoneyUtils.scaleMoney(lateFeeApplied),
                MoneyUtils.scaleMoney(interestApplied),
                MoneyUtils.scaleMoney(principalApplied),
                createdAt
        );
    }

    public UUID getId() {
        return id;
    }

    public UUID getPaymentId() {
        return paymentId;
    }

    public UUID getInstallmentId() {
        return installmentId;
    }

    public BigDecimal getLateFeeApplied() {
        return lateFeeApplied;
    }

    public BigDecimal getInterestApplied() {
        return interestApplied;
    }

    public BigDecimal getPrincipalApplied() {
        return principalApplied;
    }
}
