package com.presty.ledger.domain;

import com.presty.ledger.LedgerEntryType;
import com.presty.ledger.LedgerEntryView;
import com.presty.shared.money.MoneyUtils;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Strictly append-only ledger entry entity (no mutating setters).
 */
@Entity
@Table(name = "ledger_entries")
public class LedgerEntry {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "loan_id", nullable = false, updatable = false)
    private UUID loanId;

    @Column(name = "payment_id", updatable = false)
    private UUID paymentId;

    @Column(name = "installment_id", updatable = false)
    private UUID installmentId;

    @Enumerated(EnumType.STRING)
    @Column(name = "entry_type", length = 35, nullable = false, updatable = false)
    private LedgerEntryType entryType;

    @Column(name = "amount", precision = 18, scale = 4, nullable = false, updatable = false)
    private BigDecimal amount;

    @Column(name = "balance_after", precision = 18, scale = 4, nullable = false, updatable = false)
    private BigDecimal balanceAfter;

    @Column(name = "reference_entry_id", updatable = false)
    private UUID referenceEntryId;

    @Column(name = "notes", columnDefinition = "TEXT", updatable = false)
    private String notes;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected LedgerEntry() {
    }

    public LedgerEntry(
            UUID id,
            UUID loanId,
            UUID paymentId,
            UUID installmentId,
            LedgerEntryType entryType,
            BigDecimal amount,
            BigDecimal balanceAfter,
            UUID referenceEntryId,
            String notes,
            UUID createdBy,
            Instant createdAt
    ) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.loanId = Objects.requireNonNull(loanId, "loanId must not be null");
        this.paymentId = paymentId;
        this.installmentId = installmentId;
        this.entryType = Objects.requireNonNull(entryType, "entryType must not be null");
        this.amount = MoneyUtils.scaleMoney(Objects.requireNonNull(amount, "amount must not be null"));
        this.balanceAfter = MoneyUtils.scaleMoney(Objects.requireNonNull(balanceAfter, "balanceAfter must not be null"));
        this.referenceEntryId = referenceEntryId;
        this.notes = notes;
        this.createdBy = createdBy;
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt must not be null");
    }

    public LedgerEntryView toView() {
        return new LedgerEntryView(
                id,
                loanId,
                paymentId,
                installmentId,
                entryType,
                MoneyUtils.scaleMoney(amount),
                MoneyUtils.scaleMoney(balanceAfter),
                referenceEntryId,
                notes,
                createdBy,
                createdAt
        );
    }

    public UUID getId() {
        return id;
    }

    public UUID getLoanId() {
        return loanId;
    }

    public LedgerEntryType getEntryType() {
        return entryType;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public BigDecimal getBalanceAfter() {
        return balanceAfter;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
