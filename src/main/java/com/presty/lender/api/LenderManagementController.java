package com.presty.lender.api;

import com.presty.identity.AuthenticatedUser;
import com.presty.lender.LenderBorrowerStatus;
import com.presty.lender.LenderBorrowerView;
import com.presty.lender.LenderSettingsView;
import com.presty.lender.LendingFrequency;
import com.presty.lender.LendingInterestType;
import com.presty.lender.application.LenderBorrowerService;
import com.presty.lender.application.LenderSettingsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/lender")
@Tag(name = "Lender Management", description = "Lender default lending rules, Bridge visibility, and per-lender borrower verification/portfolio")
public class LenderManagementController {

    private final LenderSettingsService settingsService;
    private final LenderBorrowerService borrowerService;

    public LenderManagementController(
            LenderSettingsService settingsService,
            LenderBorrowerService borrowerService
    ) {
        this.settingsService = settingsService;
        this.borrowerService = borrowerService;
    }

    @GetMapping("/settings")
    @Operation(summary = "Get the authenticated lender's lending rules and Bridge visibility")
    public ResponseEntity<LenderSettingsView> getSettings(
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        return ResponseEntity.ok(settingsService.getOwnSettings(currentUser.userId()));
    }

    @PutMapping("/settings")
    @Operation(summary = "Update the authenticated lender's lending rules, allowed frequencies, and Bridge opt-in")
    public ResponseEntity<LenderSettingsView> updateSettings(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody UpdateSettingsRequest request
    ) {
        LenderSettingsView updated = settingsService.updateOwnSettings(
                currentUser.userId(),
                request.defaultInterestType(),
                request.defaultMonthlyInterestRate(),
                request.allowedFrequencies(),
                request.minAmount(),
                request.maxAmount(),
                request.minInstallments(),
                request.maxInstallments(),
                request.defaultGraceDays(),
                request.defaultDailyLateFeeRate(),
                request.minCreditScore(),
                request.acceptsPublicRequests(),
                request.description()
        );
        return ResponseEntity.ok(updated);
    }

    @GetMapping("/borrowers")
    @Operation(summary = "List borrowers linked to this lender with relationship-scoped identity profiles")
    public ResponseEntity<List<LenderBorrowerView>> listBorrowers(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestParam(required = false) LenderBorrowerStatus status
    ) {
        return ResponseEntity.ok(borrowerService.listBorrowersForLender(currentUser.userId(), status));
    }

    @PostMapping("/borrowers")
    @Operation(summary = "Directly link a registered user by email or document number to this lender's portfolio")
    public ResponseEntity<LenderBorrowerView> linkDirectBorrower(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody LinkDirectBorrowerRequest request
    ) {
        LenderBorrowerView linked = borrowerService.linkDirectBorrower(
                currentUser.userId(),
                request.email(),
                request.documentNumber(),
                request.activateImmediately(),
                request.creditLimit(),
                request.privateNotes()
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(linked);
    }

    @PostMapping("/borrowers/{userId}/verify")
    @Operation(summary = "Verify a pending borrower request and optionally assign a credit limit")
    public ResponseEntity<LenderBorrowerView> verifyBorrower(
            @PathVariable UUID userId,
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody(required = false) VerifyBorrowerRequest request
    ) {
        BigDecimal limit = request == null ? null : request.creditLimit();
        String notes = request == null ? null : request.privateNotes();
        return ResponseEntity.ok(borrowerService.verifyBorrower(currentUser.userId(), userId, limit, notes));
    }

    @PostMapping("/borrowers/{userId}/reject")
    @Operation(summary = "Reject a pending borrower verification request and start the per-lender cooldown")
    public ResponseEntity<LenderBorrowerView> rejectBorrower(
            @PathVariable UUID userId,
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody RejectBorrowerRequest request
    ) {
        return ResponseEntity.ok(borrowerService.rejectBorrower(currentUser.userId(), userId, request.reason()));
    }

    @PatchMapping("/borrowers/{userId}")
    @Operation(summary = "Update a borrower's credit limit, private notes, or local block state")
    public ResponseEntity<LenderBorrowerView> patchBorrower(
            @PathVariable UUID userId,
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody PatchBorrowerRequest request
    ) {
        return ResponseEntity.ok(borrowerService.updateBorrowerRelationship(
                currentUser.userId(),
                userId,
                request.creditLimit(),
                request.creditLimit() != null || Boolean.TRUE.equals(request.clearCreditLimit()),
                request.privateNotes(),
                request.blocked(),
                request.blockedReason()
        ));
    }

    public record UpdateSettingsRequest(
            @NotNull LendingInterestType defaultInterestType,
            @NotNull @DecimalMin("0.0") BigDecimal defaultMonthlyInterestRate,
            @NotEmpty Set<LendingFrequency> allowedFrequencies,
            @NotNull @DecimalMin("0.01") BigDecimal minAmount,
            @NotNull @DecimalMin("0.01") BigDecimal maxAmount,
            @Min(1) int minInstallments,
            @Min(1) int maxInstallments,
            @Min(0) int defaultGraceDays,
            @NotNull @DecimalMin("0.0") BigDecimal defaultDailyLateFeeRate,
            @Min(0) @Max(1000) Integer minCreditScore,
            boolean acceptsPublicRequests,
            @Size(max = 1000) String description
    ) {
    }

    public record LinkDirectBorrowerRequest(
            String email,
            String documentNumber,
            boolean activateImmediately,
            @DecimalMin("0.0") BigDecimal creditLimit,
            @Size(max = 1000) String privateNotes
    ) {
    }

    public record VerifyBorrowerRequest(
            @DecimalMin("0.0") BigDecimal creditLimit,
            @Size(max = 1000) String privateNotes
    ) {
    }

    public record RejectBorrowerRequest(
            @NotBlank @Size(max = 500) String reason
    ) {
    }

    public record PatchBorrowerRequest(
            @DecimalMin("0.0") BigDecimal creditLimit,
            Boolean clearCreditLimit,
            @Size(max = 1000) String privateNotes,
            Boolean blocked,
            @Size(max = 500) String blockedReason
    ) {
    }
}
