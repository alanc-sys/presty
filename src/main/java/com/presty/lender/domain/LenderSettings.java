package com.presty.lender.domain;

import com.presty.lender.LenderSettingsView;
import com.presty.lender.LendingFrequency;
import com.presty.lender.LendingInterestType;
import com.presty.shared.money.MoneyUtils;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@Entity
@Table(name = "lender_settings")
public class LenderSettings {

    @Id
    @Column(name = "lender_id", nullable = false, updatable = false)
    private UUID lenderId;

    @Enumerated(EnumType.STRING)
    @Column(name = "default_interest_type", length = 30, nullable = false)
    private LendingInterestType defaultInterestType;

    @Column(name = "default_monthly_interest_rate", precision = 8, scale = 6, nullable = false)
    private BigDecimal defaultMonthlyInterestRate;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(
            name = "lender_allowed_frequencies",
            joinColumns = @JoinColumn(name = "lender_id")
    )
    @Enumerated(EnumType.STRING)
    @Column(name = "frequency", length = 20, nullable = false)
    private Set<LendingFrequency> allowedFrequencies = EnumSet.noneOf(LendingFrequency.class);

    @Column(name = "min_amount", precision = 18, scale = 4, nullable = false)
    private BigDecimal minAmount;

    @Column(name = "max_amount", precision = 18, scale = 4, nullable = false)
    private BigDecimal maxAmount;

    @Column(name = "min_installments", nullable = false)
    private int minInstallments;

    @Column(name = "max_installments", nullable = false)
    private int maxInstallments;

    @Column(name = "default_grace_days", nullable = false)
    private int defaultGraceDays;

    @Column(name = "default_daily_late_fee_rate", precision = 8, scale = 6, nullable = false)
    private BigDecimal defaultDailyLateFeeRate;

    @Column(name = "min_credit_score")
    private Integer minCreditScore;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected LenderSettings() {
    }

    public static LenderSettings createDefaults(UUID lenderId, Instant now) {
        LenderSettings settings = new LenderSettings();
        settings.lenderId = Objects.requireNonNull(lenderId, "lenderId must not be null");
        settings.defaultInterestType = LendingInterestType.FRENCH_AMORTIZATION;
        settings.defaultMonthlyInterestRate = MoneyUtils.scaleRate(new BigDecimal("0.100000"));
        settings.allowedFrequencies = EnumSet.of(
                LendingFrequency.WEEKLY,
                LendingFrequency.BIWEEKLY,
                LendingFrequency.MONTHLY
        );
        settings.minAmount = MoneyUtils.scaleMoney(new BigDecimal("10000.00"));
        settings.maxAmount = MoneyUtils.scaleMoney(new BigDecimal("500000.00"));
        settings.minInstallments = 1;
        settings.maxInstallments = 12;
        settings.defaultGraceDays = 2;
        settings.defaultDailyLateFeeRate = MoneyUtils.scaleRate(new BigDecimal("0.005000"));
        settings.minCreditScore = null;
        settings.updatedAt = Objects.requireNonNull(now, "now must not be null");
        return settings;
    }

    public void update(
            LendingInterestType defaultInterestType,
            BigDecimal defaultMonthlyInterestRate,
            Set<LendingFrequency> allowedFrequencies,
            BigDecimal minAmount,
            BigDecimal maxAmount,
            int minInstallments,
            int maxInstallments,
            int defaultGraceDays,
            BigDecimal defaultDailyLateFeeRate,
            Integer minCreditScore,
            Instant now
    ) {
        this.defaultInterestType = defaultInterestType;
        this.defaultMonthlyInterestRate = MoneyUtils.scaleRate(defaultMonthlyInterestRate);
        this.allowedFrequencies = EnumSet.copyOf(allowedFrequencies);
        this.minAmount = MoneyUtils.scaleMoney(minAmount);
        this.maxAmount = MoneyUtils.scaleMoney(maxAmount);
        this.minInstallments = minInstallments;
        this.maxInstallments = maxInstallments;
        this.defaultGraceDays = defaultGraceDays;
        this.defaultDailyLateFeeRate = MoneyUtils.scaleRate(defaultDailyLateFeeRate);
        this.minCreditScore = minCreditScore;
        this.updatedAt = now;
    }

    public LenderSettingsView toView(Lender lender) {
        return new LenderSettingsView(
                lenderId,
                defaultInterestType,
                defaultMonthlyInterestRate,
                Set.copyOf(allowedFrequencies),
                MoneyUtils.scaleMoney(minAmount),
                MoneyUtils.scaleMoney(maxAmount),
                minInstallments,
                maxInstallments,
                defaultGraceDays,
                defaultDailyLateFeeRate,
                minCreditScore,
                lender.isAcceptsPublicRequests(),
                lender.getDescription(),
                updatedAt
        );
    }

    public UUID getLenderId() {
        return lenderId;
    }

    public LendingInterestType getDefaultInterestType() {
        return defaultInterestType;
    }

    public BigDecimal getDefaultMonthlyInterestRate() {
        return defaultMonthlyInterestRate;
    }

    public Set<LendingFrequency> getAllowedFrequencies() {
        return Set.copyOf(allowedFrequencies);
    }

    public BigDecimal getMinAmount() {
        return minAmount;
    }

    public BigDecimal getMaxAmount() {
        return maxAmount;
    }

    public int getMinInstallments() {
        return minInstallments;
    }

    public int getMaxInstallments() {
        return maxInstallments;
    }

    public int getDefaultGraceDays() {
        return defaultGraceDays;
    }

    public BigDecimal getDefaultDailyLateFeeRate() {
        return defaultDailyLateFeeRate;
    }

    public Integer getMinCreditScore() {
        return minCreditScore;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
