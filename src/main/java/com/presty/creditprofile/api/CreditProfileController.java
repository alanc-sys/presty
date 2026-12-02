package com.presty.creditprofile.api;

import com.presty.creditprofile.CreditProfileFacade;
import com.presty.creditprofile.CreditProfileView;
import com.presty.identity.AuthenticatedUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/credit-profiles")
@Tag(name = "Credit Profile", description = "Cross-lender credit history, deterministic internal score (0–1000), and cached BCRA report")
public class CreditProfileController {

    private final CreditProfileFacade creditProfileFacade;

    public CreditProfileController(CreditProfileFacade creditProfileFacade) {
        this.creditProfileFacade = creditProfileFacade;
    }

    @GetMapping("/me")
    @Operation(summary = "Retrieve authenticated user's own credit profile and score breakdown")
    public CreditProfileView getOwnCreditProfile(@AuthenticationPrincipal AuthenticatedUser actor) {
        return creditProfileFacade.getOwnCreditProfile(actor);
    }

    @GetMapping("/{userId}")
    @Operation(summary = "Retrieve a borrower's credit profile (requires self, ADMIN, or existing lender-borrower link)")
    public CreditProfileView getCreditProfile(
            @AuthenticationPrincipal AuthenticatedUser actor,
            @PathVariable UUID userId
    ) {
        return creditProfileFacade.getCreditProfileForActor(actor, userId);
    }
}
