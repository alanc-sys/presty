package com.presty.lender.api;

import com.presty.identity.AuthenticatedUser;
import com.presty.lender.LenderSummary;
import com.presty.lender.application.LenderOnboardingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/lenders")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin Lender Onboarding", description = "ADMIN approval, direct creation, rejection, and suspension of lenders")
public class LenderAdminController {

    private final LenderOnboardingService onboardingService;

    public LenderAdminController(LenderOnboardingService onboardingService) {
        this.onboardingService = onboardingService;
    }

    @GetMapping("/pending")
    @Operation(summary = "List pending lender onboarding applications")
    public ResponseEntity<List<LenderSummary>> listPending() {
        return ResponseEntity.ok(onboardingService.listPendingApplications());
    }

    @PostMapping
    @Operation(summary = "Create an immediately APPROVED lender account for an existing user")
    public ResponseEntity<LenderSummary> createDirect(
            @AuthenticationPrincipal AuthenticatedUser admin,
            @Valid @RequestBody CreateLenderDirectRequest request
    ) {
        LenderSummary created = onboardingService.createApprovedLenderByAdmin(
                request.userId(),
                request.displayName(),
                request.description(),
                request.acceptsPublicRequests(),
                admin.userId()
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PostMapping("/{id}/approve")
    @Operation(summary = "Approve a lender application and generate its unique invite code")
    public ResponseEntity<LenderSummary> approve(
            @PathVariable UUID id,
            @AuthenticationPrincipal AuthenticatedUser admin
    ) {
        return ResponseEntity.ok(onboardingService.approveLender(id, admin.userId()));
    }

    @PostMapping("/{id}/reject")
    @Operation(summary = "Reject a pending lender application")
    public ResponseEntity<LenderSummary> reject(
            @PathVariable UUID id,
            @Valid @RequestBody ReasonRequest request
    ) {
        return ResponseEntity.ok(onboardingService.rejectLender(id, request.reason()));
    }

    @PostMapping("/{id}/suspend")
    @Operation(summary = "Suspend an active lender account")
    public ResponseEntity<LenderSummary> suspend(
            @PathVariable UUID id,
            @Valid @RequestBody ReasonRequest request
    ) {
        return ResponseEntity.ok(onboardingService.suspendLender(id, request.reason()));
    }

    public record CreateLenderDirectRequest(
            @NotNull UUID userId,
            @NotBlank @Size(max = 160) String displayName,
            @Size(max = 1000) String description,
            boolean acceptsPublicRequests
    ) {
    }

    public record ReasonRequest(
            @NotBlank @Size(max = 500) String reason
    ) {
    }
}
