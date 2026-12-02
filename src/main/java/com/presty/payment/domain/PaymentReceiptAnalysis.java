package com.presty.payment.domain;

import com.presty.payment.ReceiptAnalysisStatus;
import com.presty.payment.ReceiptAnalysisView;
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
@Table(name = "payment_receipt_analyses")
public class PaymentReceiptAnalysis {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "payment_id", nullable = false, unique = true, updatable = false)
    private UUID paymentId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 20, nullable = false)
    private ReceiptAnalysisStatus status;

    @Column(name = "extracted_amount", precision = 18, scale = 4)
    private BigDecimal extractedAmount;

    @Column(name = "extracted_payment_date")
    private LocalDate extractedPaymentDate;

    @Column(name = "extracted_reference_code", length = 120)
    private String extractedReferenceCode;

    @Column(name = "extracted_destination", length = 120)
    private String extractedDestination;

    @Column(name = "confidence_score", precision = 5, scale = 4)
    private BigDecimal confidenceScore;

    @Column(name = "amount_matches")
    private Boolean amountMatches;

    @Column(name = "duplicate_reference_flag", nullable = false)
    private boolean duplicateReferenceFlag;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "raw_extraction_json", columnDefinition = "jsonb")
    private String rawExtractionJson;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "analyzed_at")
    private Instant analyzedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected PaymentReceiptAnalysis() {
    }

    public static PaymentReceiptAnalysis createPending(UUID id, UUID paymentId, Instant now) {
        PaymentReceiptAnalysis analysis = new PaymentReceiptAnalysis();
        analysis.id = Objects.requireNonNull(id, "id must not be null");
        analysis.paymentId = Objects.requireNonNull(paymentId, "paymentId must not be null");
        analysis.status = ReceiptAnalysisStatus.PENDING;
        analysis.duplicateReferenceFlag = false;
        analysis.createdAt = Objects.requireNonNull(now, "now must not be null");
        analysis.updatedAt = now;
        return analysis;
    }

    public ReceiptAnalysisView toView() {
        return new ReceiptAnalysisView(
                id,
                paymentId,
                status,
                extractedAmount == null ? null : MoneyUtils.scaleMoney(extractedAmount),
                extractedPaymentDate,
                extractedReferenceCode,
                extractedDestination,
                confidenceScore,
                amountMatches,
                duplicateReferenceFlag,
                errorMessage,
                analyzedAt,
                createdAt,
                updatedAt
        );
    }

    public UUID getId() {
        return id;
    }

    public UUID getPaymentId() {
        return paymentId;
    }

    public ReceiptAnalysisStatus getStatus() {
        return status;
    }
}
