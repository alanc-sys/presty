package com.presty.lender.application;

import com.presty.identity.IdentityFacade;
import com.presty.identity.IdentityProfileView;
import com.presty.identity.UserSummary;
import com.presty.lender.LenderApprovalStatus;
import com.presty.lender.LenderBorrowerStatus;
import com.presty.lender.LenderBorrowerView;
import com.presty.lender.LendingFrequency;
import com.presty.lender.PublicLenderDirectoryItem;
import com.presty.lender.RelationshipOrigin;
import com.presty.lender.domain.Lender;
import com.presty.lender.domain.LenderBorrower;
import com.presty.lender.domain.LenderSettings;
import com.presty.lender.persistence.LenderBorrowerRepository;
import com.presty.lender.persistence.LenderRepository;
import com.presty.lender.persistence.LenderSettingsRepository;
import com.presty.shared.config.PrestyProperties;
import com.presty.shared.error.BusinessRuleException;
import com.presty.shared.error.ConflictException;
import com.presty.shared.error.ForbiddenOperationException;
import com.presty.shared.error.ResourceNotFoundException;
import com.presty.shared.money.MoneyUtils;
import com.presty.shared.time.BusinessClock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class LenderBorrowerService {

    private final LenderRepository lenderRepository;
    private final LenderSettingsRepository settingsRepository;
    private final LenderBorrowerRepository borrowerRepository;
    private final LenderSettingsService lenderSettingsService;
    private final IdentityFacade identityFacade;
    private final PrestyProperties properties;
    private final BusinessClock clock;

    public LenderBorrowerService(
            LenderRepository lenderRepository,
            LenderSettingsRepository settingsRepository,
            LenderBorrowerRepository borrowerRepository,
            LenderSettingsService lenderSettingsService,
            IdentityFacade identityFacade,
            PrestyProperties properties,
            BusinessClock clock
    ) {
        this.lenderRepository = lenderRepository;
        this.settingsRepository = settingsRepository;
        this.borrowerRepository = borrowerRepository;
        this.lenderSettingsService = lenderSettingsService;
        this.identityFacade = identityFacade;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<PublicLenderDirectoryItem> listPublicDirectory(
            LendingFrequency frequencyFilter,
            Integer maxMinCreditScore
    ) {
        List<Lender> publicLenders = lenderRepository
                .findByApprovalStatusAndActiveTrueAndAcceptsPublicRequestsTrueOrderByDisplayNameAsc(
                        LenderApprovalStatus.APPROVED
                );

        return publicLenders.stream()
                .map(lender -> settingsRepository.findById(lender.getId())
                        .map(settings -> toDirectoryItem(lender, settings))
                        .orElse(null))
                .filter(item -> item != null)
                .filter(item -> frequencyFilter == null || item.allowedFrequencies().contains(frequencyFilter))
                .filter(item -> maxMinCreditScore == null
                        || item.minCreditScore() == null
                        || item.minCreditScore() <= maxMinCreditScore)
                .toList();
    }

    @Transactional
    public LenderBorrowerView joinByInviteCode(UUID borrowerUserId, String inviteCode) {
        UserSummary borrower = requireEligibleBorrowerWithCompletedProfile(borrowerUserId);

        Lender lender = lenderRepository.findByInviteCodeIgnoreCase(inviteCode.trim())
                .filter(Lender::isOperational)
                .orElseThrow(() -> new ResourceNotFoundException("INVALID_INVITE_CODE", "Lender invite code not found or inactive"));

        return submitVerificationRequest(borrower, lender, RelationshipOrigin.INVITE_LINK);
    }

    @Transactional
    public LenderBorrowerView requestBridgeVerification(UUID borrowerUserId, UUID lenderId) {
        UserSummary borrower = requireEligibleBorrowerWithCompletedProfile(borrowerUserId);

        Lender lender = lenderRepository.findById(lenderId)
                .orElseThrow(() -> new ResourceNotFoundException("LENDER_NOT_FOUND", "Lender not found: " + lenderId));

        if (!lender.isOperational() || !lender.isAcceptsPublicRequests()) {
            throw new BusinessRuleException(
                    "LENDER_NOT_ACCEPTING_PUBLIC_REQUESTS",
                    "This lender is not accepting public Bridge verification requests"
            );
        }

        return submitVerificationRequest(borrower, lender, RelationshipOrigin.BRIDGE);
    }

    @Transactional(readOnly = true)
    public List<LenderBorrowerView> listBorrowersForLender(UUID lenderUserId, LenderBorrowerStatus statusFilter) {
        Lender lender = lenderSettingsService.getOperationalLenderForUser(lenderUserId);
        List<LenderBorrower> relations = statusFilter == null
                ? borrowerRepository.findByLenderIdOrderByCreatedAtDesc(lender.getId())
                : borrowerRepository.findByLenderIdAndStatusOrderByCreatedAtDesc(lender.getId(), statusFilter);

        return relations.stream()
                .map(this::toViewWithScopedProfile)
                .toList();
    }

    @Transactional
    public LenderBorrowerView linkDirectBorrower(
            UUID lenderUserId,
            String email,
            String documentNumber,
            boolean activateImmediately,
            BigDecimal creditLimit,
            String privateNotes
    ) {
        Lender lender = lenderSettingsService.getOperationalLenderForUser(lenderUserId);
        validateCreditLimit(creditLimit);

        UserSummary borrower = resolveBorrowerByEmailOrDocument(email, documentNumber);
        if (borrower.id().equals(lender.getUserId())) {
            throw new BusinessRuleException("SELF_LINK_NOT_ALLOWED", "Lender cannot add themselves as a borrower");
        }
        if (!borrower.isGloballyActive()) {
            throw new BusinessRuleException("BORROWER_NOT_ACTIVE", "Target borrower account is not globally ACTIVE");
        }

        Instant now = clock.now();
        Optional<LenderBorrower> existingOpt = borrowerRepository.findByLenderIdAndBorrowerUserId(lender.getId(), borrower.id());
        LenderBorrower relationship;

        if (existingOpt.isPresent()) {
            relationship = existingOpt.get();
            if (relationship.getStatus() == LenderBorrowerStatus.BLOCKED) {
                throw new ConflictException("BORROWER_BLOCKED", "Borrower is blocked; unblock them explicitly via PATCH");
            }
            // Direct lender action bypasses post-REJECTED cooldown
            if (activateImmediately) {
                relationship.verify(lenderUserId, creditLimit, trimOrNull(privateNotes), now);
            } else {
                relationship.reopenAsPending(RelationshipOrigin.DIRECT, now);
                relationship.updatePortfolioMetadata(creditLimit, creditLimit != null, trimOrNull(privateNotes), now);
            }
        } else {
            relationship = activateImmediately
                    ? LenderBorrower.createActiveDirect(
                            UUID.randomUUID(),
                            lender.getId(),
                            borrower.id(),
                            lenderUserId,
                            creditLimit,
                            trimOrNull(privateNotes),
                            now
                    )
                    : LenderBorrower.createPending(
                            UUID.randomUUID(),
                            lender.getId(),
                            borrower.id(),
                            RelationshipOrigin.DIRECT,
                            now
                    );
            if (!activateImmediately && (creditLimit != null || privateNotes != null)) {
                relationship.updatePortfolioMetadata(creditLimit, creditLimit != null, trimOrNull(privateNotes), now);
            }
        }

        borrowerRepository.save(relationship);
        return toViewWithScopedProfile(relationship);
    }

    @Transactional
    public LenderBorrowerView verifyBorrower(
            UUID lenderUserId,
            UUID borrowerUserId,
            BigDecimal creditLimit,
            String privateNotes
    ) {
        Lender lender = lenderSettingsService.getOperationalLenderForUser(lenderUserId);
        validateCreditLimit(creditLimit);

        LenderBorrower relationship = getRelationshipOrThrow(lender.getId(), borrowerUserId);
        if (relationship.getStatus() != LenderBorrowerStatus.PENDING_VERIFICATION) {
            throw new BusinessRuleException(
                    "INVALID_RELATIONSHIP_STATE",
                    "Only PENDING_VERIFICATION requests can be verified"
            );
        }

        UserSummary borrower = identityFacade.getSummaryById(borrowerUserId);
        if (!borrower.isGloballyActive()) {
            throw new BusinessRuleException("BORROWER_NOT_ACTIVE", "Borrower global account is not ACTIVE");
        }

        relationship.verify(lenderUserId, creditLimit, trimOrNull(privateNotes), clock.now());
        borrowerRepository.save(relationship);
        return toViewWithScopedProfile(relationship);
    }

    @Transactional
    public LenderBorrowerView rejectBorrower(UUID lenderUserId, UUID borrowerUserId, String reason) {
        Lender lender = lenderSettingsService.getOperationalLenderForUser(lenderUserId);
        LenderBorrower relationship = getRelationshipOrThrow(lender.getId(), borrowerUserId);

        if (relationship.getStatus() != LenderBorrowerStatus.PENDING_VERIFICATION) {
            throw new BusinessRuleException(
                    "INVALID_RELATIONSHIP_STATE",
                    "Only PENDING_VERIFICATION requests can be rejected"
            );
        }

        Instant now = clock.now();
        Instant cooldownUntil = now.plus(Duration.ofDays(properties.bridge().rejectionCooldownDays()));
        relationship.reject(reason.trim(), cooldownUntil, now);
        borrowerRepository.save(relationship);
        return toViewWithScopedProfile(relationship);
    }

    @Transactional
    public LenderBorrowerView updateBorrowerRelationship(
            UUID lenderUserId,
            UUID borrowerUserId,
            BigDecimal creditLimit,
            boolean updateCreditLimit,
            String privateNotes,
            Boolean blocked,
            String blockedReason
    ) {
        Lender lender = lenderSettingsService.getOperationalLenderForUser(lenderUserId);
        if (updateCreditLimit) {
            validateCreditLimit(creditLimit);
        }

        LenderBorrower relationship = getRelationshipOrThrow(lender.getId(), borrowerUserId);
        Instant now = clock.now();

        relationship.updatePortfolioMetadata(creditLimit, updateCreditLimit, trimOrNull(privateNotes), now);

        if (Boolean.TRUE.equals(blocked)) {
            if (blockedReason == null || blockedReason.isBlank()) {
                throw new BusinessRuleException("BLOCK_REASON_REQUIRED", "A reason is required when blocking a borrower");
            }
            relationship.block(blockedReason.trim(), now);
        } else if (Boolean.FALSE.equals(blocked) && relationship.getStatus() == LenderBorrowerStatus.BLOCKED) {
            relationship.unblock(now);
        }

        borrowerRepository.save(relationship);
        return toViewWithScopedProfile(relationship);
    }

    private LenderBorrowerView submitVerificationRequest(
            UserSummary borrower,
            Lender lender,
            RelationshipOrigin origin
    ) {
        if (borrower.id().equals(lender.getUserId())) {
            throw new BusinessRuleException("SELF_VERIFICATION_NOT_ALLOWED", "Lender cannot request verification from themselves");
        }

        Instant now = clock.now();
        Optional<LenderBorrower> existingOpt = borrowerRepository.findByLenderIdAndBorrowerUserId(lender.getId(), borrower.id());

        if (existingOpt.isPresent()) {
            LenderBorrower existing = existingOpt.get();
            switch (existing.getStatus()) {
                case BLOCKED -> throw new ForbiddenOperationException(
                        "BORROWER_BLOCKED_BY_LENDER",
                        "You are blocked from requesting verification with this lender"
                );
                case ACTIVE -> throw new ConflictException(
                        "ALREADY_VERIFIED_WITH_LENDER",
                        "You are already verified with this lender"
                );
                case PENDING_VERIFICATION -> throw new ConflictException(
                        "VERIFICATION_ALREADY_PENDING",
                        "A verification request with this lender is already pending"
                );
                case REJECTED -> {
                    if (existing.getCooldownUntil() != null && existing.getCooldownUntil().isAfter(now)) {
                        throw new BusinessRuleException(
                                "VERIFICATION_COOLDOWN_ACTIVE",
                                "You must wait until the cooldown period expires before reapplying to this lender",
                                Map.of("cooldownUntil", existing.getCooldownUntil())
                        );
                    }
                    enforceMaxPendingLimit(borrower.id());
                    existing.reopenAsPending(origin, now);
                    borrowerRepository.save(existing);
                    return existing.toView(null);
                }
            }
        }

        enforceMaxPendingLimit(borrower.id());
        LenderBorrower created = LenderBorrower.createPending(
                UUID.randomUUID(),
                lender.getId(),
                borrower.id(),
                origin,
                now
        );
        borrowerRepository.save(created);
        return created.toView(null);
    }

    private UserSummary requireEligibleBorrowerWithCompletedProfile(UUID borrowerUserId) {
        UserSummary borrower = identityFacade.getSummaryById(borrowerUserId);
        if (!borrower.isGloballyActive()) {
            throw new ForbiddenOperationException("ACCOUNT_NOT_ACTIVE", "User account must be ACTIVE");
        }
        if (!borrower.profileCompleted()) {
            throw new BusinessRuleException(
                    "IDENTITY_PROFILE_INCOMPLETE",
                    "Complete your documentary identity profile before requesting verification from a lender"
            );
        }
        return borrower;
    }

    private void enforceMaxPendingLimit(UUID borrowerUserId) {
        int maxPending = properties.bridge().maxPendingVerificationsPerBorrower();
        long currentPending = borrowerRepository.countByBorrowerUserIdAndStatus(
                borrowerUserId,
                LenderBorrowerStatus.PENDING_VERIFICATION
        );
        if (currentPending >= maxPending) {
            throw new BusinessRuleException(
                    "MAX_PENDING_VERIFICATIONS_EXCEEDED",
                    "Maximum simultaneous pending verification requests reached (" + maxPending + ")",
                    Map.of("maxPendingVerifications", maxPending)
            );
        }
    }

    private UserSummary resolveBorrowerByEmailOrDocument(String email, String documentNumber) {
        boolean hasEmail = email != null && !email.isBlank();
        boolean hasDoc = documentNumber != null && !documentNumber.isBlank();
        if (!hasEmail && !hasDoc) {
            throw new BusinessRuleException(
                    "BORROWER_IDENTIFIER_REQUIRED",
                    "Either email or documentNumber must be provided to link a borrower"
            );
        }
        if (hasEmail) {
            return identityFacade.findSummaryByEmail(email)
                    .orElseThrow(() -> new ResourceNotFoundException("BORROWER_NOT_FOUND", "No registered user found for email"));
        }
        return identityFacade.findSummaryByDocumentNumber(documentNumber)
                .orElseThrow(() -> new ResourceNotFoundException("BORROWER_NOT_FOUND", "No registered user found for document number"));
    }

    private LenderBorrower getRelationshipOrThrow(UUID lenderId, UUID borrowerUserId) {
        return borrowerRepository.findByLenderIdAndBorrowerUserId(lenderId, borrowerUserId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "LENDER_BORROWER_NOT_FOUND",
                        "No relationship found between this lender and borrower: " + borrowerUserId
                ));
    }

    private LenderBorrowerView toViewWithScopedProfile(LenderBorrower relationship) {
        IdentityProfileView profile = relationship.grantsDocumentAndCreditAccess()
                ? identityFacade.getIdentityProfile(relationship.getBorrowerUserId())
                : null;
        return relationship.toView(profile);
    }

    private PublicLenderDirectoryItem toDirectoryItem(Lender lender, LenderSettings settings) {
        return new PublicLenderDirectoryItem(
                lender.getId(),
                lender.getDisplayName(),
                lender.getDescription(),
                settings.getDefaultInterestType(),
                settings.getDefaultMonthlyInterestRate(),
                settings.getAllowedFrequencies(),
                MoneyUtils.scaleMoney(settings.getMinAmount()),
                MoneyUtils.scaleMoney(settings.getMaxAmount()),
                settings.getMinInstallments(),
                settings.getMaxInstallments(),
                settings.getDefaultGraceDays(),
                settings.getDefaultDailyLateFeeRate(),
                settings.getMinCreditScore()
        );
    }

    private static void validateCreditLimit(BigDecimal creditLimit) {
        if (creditLimit != null && MoneyUtils.isNegative(creditLimit)) {
            throw new BusinessRuleException("INVALID_CREDIT_LIMIT", "creditLimit must be >= 0");
        }
    }

    private static String trimOrNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
