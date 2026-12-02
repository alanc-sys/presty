package com.presty.identity;

import java.util.UUID;

/**
 * Immutable security principal injected into controllers via @AuthenticationPrincipal.
 */
public record AuthenticatedUser(
        UUID userId,
        String email,
        UserRole role
) {

    public boolean isAdmin() {
        return role == UserRole.ADMIN;
    }

    public boolean isLender() {
        return role == UserRole.LENDER || role == UserRole.ADMIN;
    }
}
