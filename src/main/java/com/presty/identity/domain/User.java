package com.presty.identity.domain;

import com.presty.identity.DocumentType;
import com.presty.identity.IdentityProfileView;
import com.presty.identity.UserRole;
import com.presty.identity.UserStatus;
import com.presty.identity.UserSummary;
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
@Table(name = "users")
public class User {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "email", length = 255, nullable = false, unique = true)
    private String email;

    @Column(name = "password_hash", length = 255)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", length = 20, nullable = false)
    private UserRole role;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 30, nullable = false)
    private UserStatus status;

    @Column(name = "full_name", length = 160, nullable = false)
    private String fullName;

    @Enumerated(EnumType.STRING)
    @Column(name = "document_type", length = 20)
    private DocumentType documentType;

    @Column(name = "document_number", length = 40, unique = true)
    private String documentNumber;

    @Column(name = "phone", length = 40)
    private String phone;

    @Column(name = "address", length = 255)
    private String address;

    @Column(name = "document_file_key", length = 255)
    private String documentFileKey;

    @Column(name = "profile_completed_at")
    private Instant profileCompletedAt;

    @Column(name = "ban_reason", columnDefinition = "TEXT")
    private String banReason;

    @Column(name = "banned_at")
    private Instant bannedAt;

    @Column(name = "banned_by")
    private UUID bannedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected User() {
    }

    public User(
            UUID id,
            String email,
            String passwordHash,
            UserRole role,
            UserStatus status,
            String fullName,
            Instant now
    ) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.email = Objects.requireNonNull(email, "email must not be null");
        this.passwordHash = passwordHash;
        this.role = Objects.requireNonNull(role, "role must not be null");
        this.status = Objects.requireNonNull(status, "status must not be null");
        this.fullName = Objects.requireNonNull(fullName, "fullName must not be null");
        this.createdAt = Objects.requireNonNull(now, "now must not be null");
        this.updatedAt = now;
    }

    public void updateIdentityProfile(
            String fullName,
            DocumentType documentType,
            String documentNumber,
            String phone,
            String address,
            String documentFileKey,
            Instant now
    ) {
        this.fullName = fullName;
        this.documentType = documentType;
        this.documentNumber = documentNumber;
        this.phone = phone;
        this.address = address;
        this.documentFileKey = documentFileKey;
        if (hasCompleteDocumentaryProfile() && this.profileCompletedAt == null) {
            this.profileCompletedAt = now;
        }
        this.updatedAt = now;
    }

    public boolean hasCompleteDocumentaryProfile() {
        return documentType != null
                && isNonBlank(documentNumber)
                && isNonBlank(phone)
                && isNonBlank(address)
                && isNonBlank(documentFileKey);
    }

    public void suspend(String reason, UUID adminUserId, Instant now) {
        this.status = UserStatus.SUSPENDED;
        this.banReason = reason;
        this.bannedBy = adminUserId;
        this.bannedAt = now;
        this.updatedAt = now;
    }

    public void ban(String reason, UUID adminUserId, Instant now) {
        this.status = UserStatus.BANNED;
        this.banReason = reason;
        this.bannedBy = adminUserId;
        this.bannedAt = now;
        this.updatedAt = now;
    }

    public void unban(Instant now) {
        this.status = UserStatus.ACTIVE;
        this.banReason = null;
        this.bannedBy = null;
        this.bannedAt = null;
        this.updatedAt = now;
    }

    public void promoteToLender(Instant now) {
        if (this.role == UserRole.BORROWER) {
            this.role = UserRole.LENDER;
            this.updatedAt = now;
        }
    }

    public UserSummary toSummary() {
        return new UserSummary(
                id,
                email,
                fullName,
                role,
                status,
                profileCompletedAt != null,
                profileCompletedAt,
                createdAt
        );
    }

    public IdentityProfileView toProfileView() {
        return new IdentityProfileView(
                id,
                email,
                fullName,
                role,
                status,
                documentType,
                documentNumber,
                phone,
                address,
                documentFileKey,
                profileCompletedAt != null,
                profileCompletedAt
        );
    }

    public UUID getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public UserRole getRole() {
        return role;
    }

    public UserStatus getStatus() {
        return status;
    }

    public String getFullName() {
        return fullName;
    }

    public DocumentType getDocumentType() {
        return documentType;
    }

    public String getDocumentNumber() {
        return documentNumber;
    }

    public String getPhone() {
        return phone;
    }

    public String getAddress() {
        return address;
    }

    public String getDocumentFileKey() {
        return documentFileKey;
    }

    public Instant getProfileCompletedAt() {
        return profileCompletedAt;
    }

    public String getBanReason() {
        return banReason;
    }

    public Instant getBannedAt() {
        return bannedAt;
    }

    public UUID getBannedBy() {
        return bannedBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    private static boolean isNonBlank(String value) {
        return value != null && !value.isBlank();
    }
}
