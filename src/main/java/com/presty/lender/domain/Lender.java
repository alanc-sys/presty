package com.presty.lender.domain;

import com.presty.lender.LenderApprovalStatus;
import com.presty.lender.LenderSummary;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "lenders")
public class Lender {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false, unique = true)
    private UUID userId;

    @Column(name = "display_name", length = 160, nullable = false)
    private String displayName;

    @Column(name = "active", nullable = false)
    private boolean active;

    @Enumerated(EnumType.STRING)
    @Column(name = "approval_status", length = 25, nullable = false)
    private LenderApprovalStatus approvalStatus;

    @Column(name = "approved_by")
    private UUID approvedBy;

    @Column(name = "approved_at")
    private Instant approvedAt;

    @Column(name = "rejection_reason", columnDefinition = "TEXT")
    private String rejectionReason;

    @Column(name = "invite_code", length = 32, unique = true)
    private String inviteCode;

    @Column(name = "accepts_public_requests", nullable = false)
    private boolean acceptsPublicRequests;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Lender() {
    }

    public static Lender createPendingApplication(
            UUID id,
            UUID userId,
            String displayName,
            String description,
            Instant now
    ) {
        Lender lender = new Lender();
        lender.id = Objects.requireNonNull(id, "id must not be null");
        lender.userId = Objects.requireNonNull(userId, "userId must not be null");
        lender.displayName = Objects.requireNonNull(displayName, "displayName must not be null");
        lender.description = description;
        lender.active = false;
        lender.approvalStatus = LenderApprovalStatus.PENDING_APPROVAL;
        lender.acceptsPublicRequests = false;
        lender.createdAt = Objects.requireNonNull(now, "now must not be null");
        lender.updatedAt = now;
        return lender;
    }

    public static Lender createApprovedDirect(
            UUID id,
            UUID userId,
            String displayName,
            String description,
            String inviteCode,
            boolean acceptsPublicRequests,
            UUID approvedBy,
            Instant now
    ) {
        Lender lender = createPendingApplication(id, userId, displayName, description, now);
        lender.approve(approvedBy, inviteCode, now);
        lender.acceptsPublicRequests = acceptsPublicRequests;
        return lender;
    }

    public void approve(UUID adminUserId, String generatedInviteCode, Instant now) {
        this.approvalStatus = LenderApprovalStatus.APPROVED;
        this.active = true;
        this.approvedBy = Objects.requireNonNull(adminUserId, "adminUserId must not be null");
        this.approvedAt = now;
        this.rejectionReason = null;
        if (this.inviteCode == null || this.inviteCode.isBlank()) {
            this.inviteCode = Objects.requireNonNull(generatedInviteCode, "inviteCode must not be null");
        }
        this.updatedAt = now;
    }

    public void reject(String reason, Instant now) {
        this.approvalStatus = LenderApprovalStatus.REJECTED;
        this.active = false;
        this.acceptsPublicRequests = false;
        this.rejectionReason = reason;
        this.updatedAt = now;
    }

    public void suspend(String reason, Instant now) {
        this.approvalStatus = LenderApprovalStatus.SUSPENDED;
        this.active = false;
        this.acceptsPublicRequests = false;
        this.rejectionReason = reason;
        this.updatedAt = now;
    }

    public void updatePublicProfile(boolean acceptsPublicRequests, String description, Instant now) {
        this.acceptsPublicRequests = acceptsPublicRequests;
        this.description = description;
        this.updatedAt = now;
    }

    public boolean isOperational() {
        return active && approvalStatus == LenderApprovalStatus.APPROVED;
    }

    public LenderSummary toSummary() {
        return new LenderSummary(
                id,
                userId,
                displayName,
                active,
                approvalStatus,
                inviteCode,
                acceptsPublicRequests,
                description,
                approvedAt,
                createdAt
        );
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getDisplayName() {
        return displayName;
    }

    public boolean isActive() {
        return active;
    }

    public LenderApprovalStatus getApprovalStatus() {
        return approvalStatus;
    }

    public UUID getApprovedBy() {
        return approvedBy;
    }

    public Instant getApprovedAt() {
        return approvedAt;
    }

    public String getRejectionReason() {
        return rejectionReason;
    }

    public String getInviteCode() {
        return inviteCode;
    }

    public boolean isAcceptsPublicRequests() {
        return acceptsPublicRequests;
    }

    public String getDescription() {
        return description;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
