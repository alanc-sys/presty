package com.presty.lender;

import java.util.Optional;
import java.util.UUID;

/**
 * Public cross-module facade for lender lookup, lending rules, and relationship-scoped privacy checks.
 */
public interface LenderFacade {

    LenderSummary getLenderById(UUID lenderId);

    LenderSummary getLenderByUserId(UUID userId);

    LenderSettingsView getSettingsByLenderId(UUID lenderId);

    Optional<LenderBorrowerView> findRelationship(UUID lenderId, UUID borrowerUserId);

    /**
     * Returns true iff a relationship exists in PENDING_VERIFICATION, ACTIVE, or BLOCKED state,
     * which grants the lender access to the borrower's documentary profile and credit profile.
     */
    boolean hasDocumentAndCreditAccess(UUID lenderId, UUID borrowerUserId);

    long countActiveBlocksForBorrower(UUID borrowerUserId);
}
