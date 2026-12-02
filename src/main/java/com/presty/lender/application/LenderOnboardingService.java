package com.presty.lender.application;

import com.presty.identity.IdentityFacade;
import com.presty.identity.UserSummary;
import com.presty.lender.LenderApprovalStatus;
import com.presty.lender.LenderSummary;
import com.presty.lender.domain.Lender;
import com.presty.lender.domain.LenderSettings;
import com.presty.lender.persistence.LenderRepository;
import com.presty.lender.persistence.LenderSettingsRepository;
import com.presty.shared.config.PrestyProperties;
import com.presty.shared.error.BusinessRuleException;
import com.presty.shared.error.ConflictException;
import com.presty.shared.error.ForbiddenOperationException;
import com.presty.shared.error.ResourceNotFoundException;
import com.presty.shared.time.BusinessClock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class LenderOnboardingService {

    private static final String INVITE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int INVITE_CODE_LENGTH = 8;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final LenderRepository lenderRepository;
    private final LenderSettingsRepository settingsRepository;
    private final IdentityFacade identityFacade;
    private final PrestyProperties properties;
    private final BusinessClock clock;

    public LenderOnboardingService(
            LenderRepository lenderRepository,
            LenderSettingsRepository settingsRepository,
            IdentityFacade identityFacade,
            PrestyProperties properties,
            BusinessClock clock
    ) {
        this.lenderRepository = lenderRepository;
        this.settingsRepository = settingsRepository;
        this.identityFacade = identityFacade;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional
    public LenderSummary applyAsLender(UUID userId, String displayName, String description) {
        if (!properties.lender().publicRegistrationEnabled()) {
            throw new ForbiddenOperationException(
                    "LENDER_REGISTRATION_DISABLED",
                    "Public lender registration is currently disabled"
            );
        }

        UserSummary user = identityFacade.getSummaryById(userId);
        if (!user.isGloballyActive()) {
            throw new ForbiddenOperationException("ACCOUNT_NOT_ACTIVE", "User account must be ACTIVE to apply");
        }
        if (lenderRepository.existsByUserId(userId)) {
            throw new ConflictException("LENDER_ALREADY_EXISTS", "A lender profile already exists for this user");
        }

        Instant now = clock.now();
        Lender lender = Lender.createPendingApplication(
                UUID.randomUUID(),
                userId,
                displayName.trim(),
                trimOrNull(description),
                now
        );
        lenderRepository.save(lender);
        settingsRepository.save(LenderSettings.createDefaults(lender.getId(), now));
        return lender.toSummary();
    }

    @Transactional(readOnly = true)
    public List<LenderSummary> listPendingApplications() {
        return lenderRepository.findByApprovalStatusOrderByCreatedAtAsc(LenderApprovalStatus.PENDING_APPROVAL)
                .stream()
                .map(Lender::toSummary)
                .toList();
    }

    @Transactional
    public LenderSummary createApprovedLenderByAdmin(
            UUID targetUserId,
            String displayName,
            String description,
            boolean acceptsPublicRequests,
            UUID adminUserId
    ) {
        UserSummary user = identityFacade.getSummaryById(targetUserId);
        if (!user.isGloballyActive()) {
            throw new BusinessRuleException("USER_NOT_ACTIVE", "Target user must be globally ACTIVE");
        }
        if (lenderRepository.existsByUserId(targetUserId)) {
            throw new ConflictException("LENDER_ALREADY_EXISTS", "A lender profile already exists for this user");
        }

        Instant now = clock.now();
        Lender lender = Lender.createApprovedDirect(
                UUID.randomUUID(),
                targetUserId,
                displayName.trim(),
                trimOrNull(description),
                generateUniqueInviteCode(),
                acceptsPublicRequests,
                adminUserId,
                now
        );
        lenderRepository.save(lender);
        settingsRepository.save(LenderSettings.createDefaults(lender.getId(), now));
        identityFacade.promoteToLender(targetUserId);
        return lender.toSummary();
    }

    @Transactional
    public LenderSummary approveLender(UUID lenderId, UUID adminUserId) {
        Lender lender = getLenderOrThrow(lenderId);
        if (lender.getApprovalStatus() == LenderApprovalStatus.APPROVED && lender.isActive()) {
            return lender.toSummary();
        }
        UserSummary user = identityFacade.getSummaryById(lender.getUserId());
        if (!user.isGloballyActive()) {
            throw new BusinessRuleException("USER_NOT_ACTIVE", "Cannot approve a lender whose global account is not ACTIVE");
        }

        String code = lender.getInviteCode() != null ? lender.getInviteCode() : generateUniqueInviteCode();
        lender.approve(adminUserId, code, clock.now());
        lenderRepository.save(lender);
        identityFacade.promoteToLender(lender.getUserId());
        return lender.toSummary();
    }

    @Transactional
    public LenderSummary rejectLender(UUID lenderId, String reason) {
        Lender lender = getLenderOrThrow(lenderId);
        if (lender.getApprovalStatus() != LenderApprovalStatus.PENDING_APPROVAL) {
            throw new BusinessRuleException(
                    "INVALID_LENDER_STATE",
                    "Only PENDING_APPROVAL lender applications can be rejected"
            );
        }
        lender.reject(reason.trim(), clock.now());
        lenderRepository.save(lender);
        return lender.toSummary();
    }

    @Transactional
    public LenderSummary suspendLender(UUID lenderId, String reason) {
        Lender lender = getLenderOrThrow(lenderId);
        lender.suspend(reason.trim(), clock.now());
        lenderRepository.save(lender);
        return lender.toSummary();
    }

    private Lender getLenderOrThrow(UUID lenderId) {
        return lenderRepository.findById(lenderId)
                .orElseThrow(() -> new ResourceNotFoundException("LENDER_NOT_FOUND", "Lender not found: " + lenderId));
    }

    private String generateUniqueInviteCode() {
        for (int attempt = 0; attempt < 20; attempt++) {
            StringBuilder sb = new StringBuilder("PRESTY-");
            for (int i = 0; i < INVITE_CODE_LENGTH; i++) {
                sb.append(INVITE_ALPHABET.charAt(RANDOM.nextInt(INVITE_ALPHABET.length())));
            }
            String candidate = sb.toString();
            if (!lenderRepository.existsByInviteCodeIgnoreCase(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("Failed to generate a unique lender invite code");
    }

    private static String trimOrNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
