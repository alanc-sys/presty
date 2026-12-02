package com.presty.identity;

import java.time.Instant;
import java.util.UUID;

/**
 * Public read projection of a global user account exposed across Spring Modulith boundaries.
 */
public record UserSummary(
        UUID id,
        String email,
        String fullName,
        UserRole role,
        UserStatus status,
        boolean profileCompleted,
        Instant profileCompletedAt,
        Instant createdAt
) {

    public boolean isGloballyActive() {
        return status == UserStatus.ACTIVE;
    }
}
