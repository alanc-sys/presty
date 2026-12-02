package com.presty.delinquency.domain;

import com.presty.shared.money.MoneyUtils;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "late_fee_accruals")
public class LateFeeAccrual {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "loan_id", nullable = false, updatable = false)
    private UUID loanId;

    @Column(name = "installment_id", nullable = false, updatable = false)
    private UUID installmentId;

    @Column(name = "accrual_date", nullable = false, updatable = false)
    private LocalDate accrualDate;

    @Column(name = "base_overdue_amount", precision = 18, scale = 4, nullable = false, updatable = false)
    private BigDecimal baseOverdueAmount;

    @Column(name = "daily_rate", precision = 8, scale = 6, nullable = false, updatable = false)
    private BigDecimal dailyRate;

    @Column(name = "accrued_amount", precision = 18, scale = 4, nullable = false, updatable = false)
    private BigDecimal accruedAmount;

    @Column(name = "ledger_entry_id", nullable = false, updatable = false)
    private UUID ledgerEntryId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected LateFeeAccrual() {
    }

    public LateFeeAccrual(
            UUID id,
            UUID loanId,
            UUID installmentId,
            LocalDate accrualDate,
            BigDecimal baseOverdueAmount,
            BigDecimal dailyRate,
            BigDecimal accruedAmount,
            UUID ledgerEntryId,
            Instant createdAt
    ) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.loanId = Objects.requireNonNull(loanId, "loanId must not be null");
        this.installmentId = Objects.requireNonNull(installmentId, "installmentId must not be null");
        this.accrualDate = Objects.requireNonNull(accrualDate, "accrualDate must not be null");
        this.baseOverdueAmount = MoneyUtils.scaleMoney(baseOverdueAmount);
        this.dailyRate = MoneyUtils.scaleRate(dailyRate);
        this.accruedAmount = MoneyUtils.scaleMoney(accruedAmount);
        this.ledgerEntryId = Objects.requireNonNull(ledgerEntryId, "ledgerEntryId must not be null");
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt must not be null");
    }

    public UUID getId() {
        return id;
    }

    public UUID getLoanId() {
        return loanId;
    }

    public UUID getInstallmentId() {
        return installmentId;
    }

    public LocalDate getAccrualDate() {
        return accrualDate;
    }

    public BigDecimal getAccruedAmount() {
        return accruedAmount;
    }
}
