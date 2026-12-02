package com.presty.creditprofile;

import com.presty.identity.AuthenticatedUser;

import java.util.UUID;

/**
 * Public cross-module facade for retrieving relationship-scoped borrower credit profiles.
 */
public interface CreditProfileFacade {

    CreditProfileView getOwnCreditProfile(AuthenticatedUser actor);

    CreditProfileView getCreditProfileForActor(AuthenticatedUser actor, UUID targetUserId);
}
