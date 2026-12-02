package com.presty.identity;

import java.time.Instant;
import java.util.UUID;

/**
 * Documentary identity profile view. Access to sensitive fields must be enforced by callers
 * (borrower self-access or lenders with an existing lender_borrowers relationship).
 */
public record IdentityProfileView(
        UUID userId,
        String email,
        String fullName,
        UserRole role,
        UserStatus status,
        DocumentType documentType,
        String documentNumber,
        String phone,
        String address,
        String documentFileKey,
        boolean profileCompleted,
        Instant profileCompletedAt
) {
}
