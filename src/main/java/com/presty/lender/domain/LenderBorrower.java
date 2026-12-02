package com.presty.lender.domain;

import com.presty.identity.IdentityProfileView;
import com.presty.lender.LenderBorrowerStatus;
import com.presty.lender.LenderBorrowerView;
import com.presty.lender.RelationshipOrigin;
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

@Entity
@Table(name = "lender_borrowers")
public class LenderBorrower {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "lender_id", nullable = false)
    private UUID lenderId;

    @Column(name = "borrower_user_id", nullable = false)
    private UUID borrowerUserId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 20, nullable = false)
    private LenderBorrowerStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "origin", length = 20, nullable = false)
    private RelationshipOrigin origin;

    @Column(name = "credit_limit", precision = 18, scale = 4)
    private BigDecimal creditLimit;

    @Column(name = "private_notes", columnDefinition = "TEXT")
    private String privateNotes;

    @Column(name = "verified_at")
    private Instant verifiedAt;

    @Column(name = "verified_by")
    private UUID verifiedBy;

    @Column(name = "rejected_reason", columnDefinition = "TEXT")
    private String rejectedReason;

    @Column(name = "rejected_at")
    private Instant rejectedAt;

    @Column(name = "cooldown_until")
    private Instant cooldownUntil;

    @Column(name = "blocked_reason", columnDefinition = "TEXT")
    private String blockedReason;

    @Column(name = "blocked_at")
    private Instant blockedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected LenderBorrower() {
    }

    public static LenderBorrower createPending(
            UUID id,
            UUID lenderId,
            UUID borrowerUserId,
            RelationshipOrigin origin,
            Instant now
    ) {
        LenderBorrower rel = new LenderBorrower();
        rel.id = Objects.requireNonNull(id, "id must not be null");
        rel.lenderId = Objects.requireNonNull(lenderId, "lenderId must not be null");
        rel.borrowerUserId = Objects.requireNonNull(borrowerUserId, "borrowerUserId must not be null");
        rel.status = LenderBorrowerStatus.PENDING_VERIFICATION;
        rel.origin = Objects.requireNonNull(origin, "origin must not be null");
        rel.createdAt = Objects.requireNonNull(now, "now must not be null");
        rel.updatedAt = now;
        return rel;
    }

    public static LenderBorrower createActiveDirect(
            UUID id,
            UUID lenderId,
            UUID borrowerUserId,
            UUID verifiedByUserId,
            BigDecimal creditLimit,
            String privateNotes,
            Instant now
    ) {
        LenderBorrower rel = createPending(id, lenderId, borrowerUserId, RelationshipOrigin.DIRECT, now);
        rel.verify(verifiedByUserId, creditLimit, privateNotes, now);
        return rel;
    }

    public void reopenAsPending(RelationshipOrigin newOrigin, Instant now) {
        this.status = LenderBorrowerStatus.PENDING_VERIFICATION;
        this.origin = Objects.requireNonNull(newOrigin, "newOrigin must not be null");
        this.rejectedReason = null;
        this.rejectedAt = null;
        this.cooldownUntil = null;
        this.updatedAt = now;
    }

    public void verify(UUID verifiedByUserId, BigDecimal creditLimit, String privateNotes, Instant now) {
        this.status = LenderBorrowerStatus.ACTIVE;
        this.verifiedBy = Objects.requireNonNull(verifiedByUserId, "verifiedByUserId must not be null");
        this.verifiedAt = now;
        if (creditLimit != null) {
            this.creditLimit = MoneyUtils.scaleMoney(creditLimit);
        }
        if (privateNotes != null) {
            this.privateNotes = privateNotes;
        }
        this.rejectedReason = null;
        this.rejectedAt = null;
        this.cooldownUntil = null;
        this.blockedReason = null;
        this.blockedAt = null;
        this.updatedAt = now;
    }

    public void reject(String reason, Instant cooldownUntil, Instant now) {
        this.status = LenderBorrowerStatus.REJECTED;
        this.rejectedReason = reason;
        this.rejectedAt = now;
        this.cooldownUntil = cooldownUntil;
        this.updatedAt = now;
    }

    public void block(String reason, Instant now) {
        this.status = LenderBorrowerStatus.BLOCKED;
        this.blockedReason = reason;
        this.blockedAt = now;
        this.updatedAt = now;
    }

    public void unblock(Instant now) {
        this.status = LenderBorrowerStatus.ACTIVE;
        this.blockedReason = null;
        this.blockedAt = null;
        this.updatedAt = now;
    }

    public void updatePortfolioMetadata(BigDecimal creditLimit, boolean updateCreditLimit, String privateNotes, Instant now) {
        if (updateCreditLimit) {
            this.creditLimit = creditLimit == null ? null : MoneyUtils.scaleMoney(creditLimit);
        }
        if (privateNotes != null) {
            this.privateNotes = privateNotes;
        }
        this.updatedAt = now;
    }

    public boolean grantsDocumentAndCreditAccess() {
        return status == LenderBorrowerStatus.PENDING_VERIFICATION
                || status == LenderBorrowerStatus.ACTIVE
                || status == LenderBorrowerStatus.BLOCKED;
    }

    public LenderBorrowerView toView(IdentityProfileView profileOrNull) {
        return new LenderBorrowerView(
                id,
                lenderId,
                borrowerUserId,
                status,
                origin,
                creditLimit == null ? null : MoneyUtils.scaleMoney(creditLimit),
                privateNotes,
                verifiedAt,
                rejectedReason,
                rejectedAt,
                cooldownUntil,
                blockedReason,
                blockedAt,
                grantsDocumentAndCreditAccess() ? profileOrNull : null,
                createdAt,
                updatedAt
        );
    }

    public UUID getId() {
        return id;
    }

    public UUID getLenderId() {
        return lenderId;
    }

    public UUID getBorrowerUserId() {
        return borrowerUserId;
    }

    public LenderBorrowerStatus getStatus() {
        return status;
    }

    public RelationshipOrigin getOrigin() {
        return origin;
    }

    public BigDecimal getCreditLimit() {
        return creditLimit;
    }

    public String getPrivateNotes() {
        return privateNotes;
    }

    public Instant getVerifiedAt() {
        return verifiedAt;
    }

    public UUID getVerifiedBy() {
        return verifiedBy;
    }

    public String getRejectedReason() {
        return rejectedReason;
    }

    public Instant getRejectedAt() {
        return rejectedAt;
    }

    public Instant getCooldownUntil() {
        return cooldownUntil;
    }

    public String getBlockedReason() {
        return blockedReason;
    }

    public Instant getBlockedAt() {
        return blockedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
