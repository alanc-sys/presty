package com.presty.identity;

import java.util.Optional;
import java.util.UUID;

/**
 * Public cross-module facade for the identity domain.
 * Prevents external modules from accessing identity JPA entities or repositories directly.
 */
public interface IdentityFacade {

    Optional<UserSummary> findSummaryById(UUID userId);

    UserSummary getSummaryById(UUID userId);

    Optional<UserSummary> findSummaryByEmail(String email);

    Optional<UserSummary> findSummaryByDocumentNumber(String documentNumber);

    IdentityProfileView getIdentityProfile(UUID userId);

    void promoteToLender(UUID userId);
}
