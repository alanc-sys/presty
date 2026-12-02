package com.presty.lender.api;

import com.presty.identity.AuthenticatedUser;
import com.presty.lender.LenderBorrowerView;
import com.presty.lender.LenderSummary;
import com.presty.lender.LendingFrequency;
import com.presty.lender.PublicLenderDirectoryItem;
import com.presty.lender.application.LenderBorrowerService;
import com.presty.lender.application.LenderOnboardingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/lenders")
@Tag(name = "Lenders & Bridge Directory", description = "Lender self-application, opt-in Bridge directory, invite codes, and verification requests")
public class LenderDirectoryController {

    private final LenderOnboardingService onboardingService;
    private final LenderBorrowerService borrowerService;

    public LenderDirectoryController(
            LenderOnboardingService onboardingService,
            LenderBorrowerService borrowerService
    ) {
        this.onboardingService = onboardingService;
        this.borrowerService = borrowerService;
    }

    @PostMapping("/apply")
    @Operation(summary = "Apply to become a Presty lender (enters PENDING_APPROVAL for ADMIN review)")
    public ResponseEntity<LenderSummary> apply(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody ApplyLenderRequest request
    ) {
        LenderSummary created = onboardingService.applyAsLender(
                currentUser.userId(),
                request.displayName(),
                request.description()
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/directory")
    @Operation(summary = "Browse opt-in public Bridge lenders with transparent lending rules")
    public ResponseEntity<List<PublicLenderDirectoryItem>> directory(
            @RequestParam(required = false) LendingFrequency frequency,
            @RequestParam(required = false) Integer maxMinCreditScore
    ) {
        return ResponseEntity.ok(borrowerService.listPublicDirectory(frequency, maxMinCreditScore));
    }

    @PostMapping("/join-by-code")
    @Operation(summary = "Submit a verification request to a private lender using their unique invite code")
    public ResponseEntity<LenderBorrowerView> joinByCode(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody JoinByCodeRequest request
    ) {
        LenderBorrowerView relationship = borrowerService.joinByInviteCode(
                currentUser.userId(),
                request.inviteCode()
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(relationship);
    }

    @PostMapping("/{lenderId}/verification-requests")
    @Operation(summary = "Request verification with an opt-in Bridge lender")
    public ResponseEntity<LenderBorrowerView> requestBridgeVerification(
            @PathVariable UUID lenderId,
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        LenderBorrowerView relationship = borrowerService.requestBridgeVerification(
                currentUser.userId(),
                lenderId
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(relationship);
    }

    public record ApplyLenderRequest(
            @NotBlank @Size(max = 160) String displayName,
            @Size(max = 1000) String description
    ) {
    }

    public record JoinByCodeRequest(
            @NotBlank @Size(max = 32) String inviteCode
    ) {
    }
}
