package com.presty.lender.application;

import com.presty.lender.LenderSettingsView;
import com.presty.lender.LendingFrequency;
import com.presty.lender.LendingInterestType;
import com.presty.lender.domain.Lender;
import com.presty.lender.domain.LenderSettings;
import com.presty.lender.persistence.LenderRepository;
import com.presty.lender.persistence.LenderSettingsRepository;
import com.presty.shared.error.BusinessRuleException;
import com.presty.shared.error.ForbiddenOperationException;
import com.presty.shared.error.ResourceNotFoundException;
import com.presty.shared.money.MoneyUtils;
import com.presty.shared.time.BusinessClock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

@Service
public class LenderSettingsService {

    private final LenderRepository lenderRepository;
    private final LenderSettingsRepository settingsRepository;
    private final BusinessClock clock;

    public LenderSettingsService(
            LenderRepository lenderRepository,
            LenderSettingsRepository settingsRepository,
            BusinessClock clock
    ) {
        this.lenderRepository = lenderRepository;
        this.settingsRepository = settingsRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public LenderSettingsView getOwnSettings(UUID lenderUserId) {
        Lender lender = getOperationalLenderForUser(lenderUserId);
        LenderSettings settings = getSettingsOrThrow(lender.getId());
        return settings.toView(lender);
    }

    @Transactional
    public LenderSettingsView updateOwnSettings(
            UUID lenderUserId,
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
            boolean acceptsPublicRequests,
            String description
    ) {
        Lender lender = getOperationalLenderForUser(lenderUserId);
        validateSettings(
                defaultMonthlyInterestRate,
                allowedFrequencies,
                minAmount,
                maxAmount,
                minInstallments,
                maxInstallments,
                defaultGraceDays,
                defaultDailyLateFeeRate,
                minCreditScore
        );

        Instant now = clock.now();
        LenderSettings settings = getSettingsOrThrow(lender.getId());
        settings.update(
                defaultInterestType,
                defaultMonthlyInterestRate,
                allowedFrequencies,
                minAmount,
                maxAmount,
                minInstallments,
                maxInstallments,
                defaultGraceDays,
                defaultDailyLateFeeRate,
                minCreditScore,
                now
        );
        lender.updatePublicProfile(
                acceptsPublicRequests,
                description == null || description.isBlank() ? null : description.trim(),
                now
        );

        settingsRepository.save(settings);
        lenderRepository.save(lender);
        return settings.toView(lender);
    }

    Lender getOperationalLenderForUser(UUID lenderUserId) {
        Lender lender = lenderRepository.findByUserId(lenderUserId)
                .orElseThrow(() -> new ForbiddenOperationException(
                        "LENDER_PROFILE_REQUIRED",
                        "Authenticated user does not have a lender profile"
                ));
        if (!lender.isOperational()) {
            throw new ForbiddenOperationException(
                    "LENDER_NOT_APPROVED",
                    "Lender account must be APPROVED and active to perform this action"
            );
        }
        return lender;
    }

    private LenderSettings getSettingsOrThrow(UUID lenderId) {
        return settingsRepository.findById(lenderId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "LENDER_SETTINGS_NOT_FOUND",
                        "Lender settings not found for lender: " + lenderId
                ));
    }

    private void validateSettings(
            BigDecimal monthlyRate,
            Set<LendingFrequency> allowedFrequencies,
            BigDecimal minAmount,
            BigDecimal maxAmount,
            int minInstallments,
            int maxInstallments,
            int graceDays,
            BigDecimal dailyLateFeeRate,
            Integer minCreditScore
    ) {
        if (allowedFrequencies == null || allowedFrequencies.isEmpty()) {
            throw new BusinessRuleException("EMPTY_ALLOWED_FREQUENCIES", "At least one payment frequency must be enabled");
        }
        if (MoneyUtils.isNegative(monthlyRate) || MoneyUtils.isNegative(dailyLateFeeRate)) {
            throw new BusinessRuleException("NEGATIVE_RATE_NOT_ALLOWED", "Interest and late-fee rates must be >= 0");
        }
        if (!MoneyUtils.isPositive(minAmount) || maxAmount.compareTo(minAmount) < 0) {
            throw new BusinessRuleException("INVALID_AMOUNT_RANGE", "minAmount must be > 0 and <= maxAmount");
        }
        if (minInstallments < 1 || maxInstallments < minInstallments) {
            throw new BusinessRuleException("INVALID_INSTALLMENT_RANGE", "minInstallments must be >= 1 and <= maxInstallments");
        }
        if (graceDays < 0) {
            throw new BusinessRuleException("INVALID_GRACE_DAYS", "defaultGraceDays must be >= 0");
        }
        if (minCreditScore != null && (minCreditScore < 0 || minCreditScore > 1000)) {
            throw new BusinessRuleException("INVALID_MIN_CREDIT_SCORE", "minCreditScore must be between 0 and 1000");
        }
    }
}
