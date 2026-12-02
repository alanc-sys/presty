package com.presty.lender;

import com.presty.identity.IdentityProfileView;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record LenderBorrowerView(
        UUID id,
        UUID lenderId,
        UUID borrowerUserId,
        LenderBorrowerStatus status,
        RelationshipOrigin origin,
        BigDecimal creditLimit,
        String privateNotes,
        Instant verifiedAt,
        String rejectedReason,
        Instant rejectedAt,
        Instant cooldownUntil,
        String blockedReason,
        Instant blockedAt,
        IdentityProfileView borrowerProfile,
        Instant createdAt,
        Instant updatedAt
) {

    public boolean isActiveForBorrowing() {
        return status == LenderBorrowerStatus.ACTIVE;
    }
}
