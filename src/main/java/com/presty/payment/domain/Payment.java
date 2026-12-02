package com.presty.payment.domain;

import com.presty.payment.PaymentAllocationView;
import com.presty.payment.PaymentMethod;
import com.presty.payment.PaymentStatus;
import com.presty.payment.PaymentView;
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
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "payments")
public class Payment {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "loan_id", nullable = false, updatable = false)
    private UUID loanId;

    @Column(name = "amount", precision = 18, scale = 4, nullable = false, updatable = false)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(name = "method", length = 20, nullable = false, updatable = false)
    private PaymentMethod method;

    @Column(name = "reference_code", length = 120)
    private String referenceCode;

    @Column(name = "receipt_file_key", length = 255)
    private String receiptFileKey;

    @Column(name = "payment_date", nullable = false, updatable = false)
    private LocalDate paymentDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 25, nullable = false)
    private PaymentStatus status;

    @Column(name = "reported_by_user_id", nullable = false, updatable = false)
    private UUID reportedByUserId;

    @Column(name = "confirmed_by_user_id")
    private UUID confirmedByUserId;

    @Column(name = "rejected_reason", columnDefinition = "TEXT")
    private String rejectedReason;

    @Column(name = "reversed_by_user_id")
    private UUID reversedByUserId;

    @Column(name = "reversal_reason", columnDefinition = "TEXT")
    private String reversalReason;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    @Column(name = "reversed_at")
    private Instant reversedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Payment() {
    }

    public static Payment createReported(
            UUID id,
            UUID loanId,
            BigDecimal amount,
            PaymentMethod method,
            String referenceCode,
            String receiptFileKey,
            LocalDate paymentDate,
            UUID reportedByUserId,
            Instant now
    ) {
        Payment payment = new Payment();
        payment.id = Objects.requireNonNull(id, "id must not be null");
        payment.loanId = Objects.requireNonNull(loanId, "loanId must not be null");
        payment.amount = MoneyUtils.scaleMoney(Objects.requireNonNull(amount, "amount must not be null"));
        payment.method = Objects.requireNonNull(method, "method must not be null");
        payment.referenceCode = referenceCode;
        payment.receiptFileKey = receiptFileKey;
        payment.paymentDate = Objects.requireNonNull(paymentDate, "paymentDate must not be null");
        payment.status = PaymentStatus.PENDING_VERIFICATION;
        payment.reportedByUserId = Objects.requireNonNull(reportedByUserId, "reportedByUserId must not be null");
        payment.createdAt = Objects.requireNonNull(now, "now must not be null");
        return payment;
    }

    public void confirm(UUID confirmedByUserId, Instant confirmedAt) {
        this.status = PaymentStatus.CONFIRMED;
        this.confirmedByUserId = Objects.requireNonNull(confirmedByUserId, "confirmedByUserId must not be null");
        this.confirmedAt = Objects.requireNonNull(confirmedAt, "confirmedAt must not be null");
    }

    public void reject(String reason) {
        this.status = PaymentStatus.REJECTED;
        this.rejectedReason = reason;
    }

    public void reverse(UUID reversedByUserId, String reason, Instant reversedAt) {
        this.status = PaymentStatus.REVERSED;
        this.reversedByUserId = Objects.requireNonNull(reversedByUserId, "reversedByUserId must not be null");
        this.reversalReason = Objects.requireNonNull(reason, "reason must not be null");
        this.reversedAt = Objects.requireNonNull(reversedAt, "reversedAt must not be null");
    }

    public PaymentView toView(List<PaymentAllocationView> allocations) {
        return new PaymentView(
                id,
                loanId,
                MoneyUtils.scaleMoney(amount),
                method,
                referenceCode,
                receiptFileKey,
                paymentDate,
                status,
                reportedByUserId,
                confirmedByUserId,
                rejectedReason,
                reversedByUserId,
                reversalReason,
                confirmedAt,
                reversedAt,
                createdAt,
                allocations
        );
    }

    public UUID getId() {
        return id;
    }

    public UUID getLoanId() {
        return loanId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public PaymentMethod getMethod() {
        return method;
    }

    public String getReferenceCode() {
        return referenceCode;
    }

    public String getReceiptFileKey() {
        return receiptFileKey;
    }

    public LocalDate getPaymentDate() {
        return paymentDate;
    }

    public PaymentStatus getStatus() {
        return status;
    }

    public UUID getReportedByUserId() {
        return reportedByUserId;
    }

    public Instant getConfirmedAt() {
        return confirmedAt;
    }
}
