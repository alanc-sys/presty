package com.presty.loan.api;

import com.presty.identity.AuthenticatedUser;
import com.presty.ledger.LedgerEntryView;
import com.presty.loan.InstallmentView;
import com.presty.loan.LoanSimulationView;
import com.presty.loan.LoanView;
import com.presty.loan.application.LoanService;
import com.presty.loan.domain.InterestType;
import com.presty.loan.domain.PaymentFrequency;
import com.presty.shared.idempotency.IdempotencyResult;
import com.presty.shared.idempotency.IdempotencyService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/loans")
@Tag(name = "Loans & Simulation", description = "Loan simulation, frozen requests, lender approval/disbursement, schedules, and ledger")
public class LoanController {

    private final LoanService loanService;

    public LoanController(LoanService loanService) {
        this.loanService = loanService;
    }

    @PostMapping("/simulate")
    @Operation(summary = "Simulate a loan schedule using a lender's preset rules without persisting")
    public ResponseEntity<LoanSimulationView> simulate(@Valid @RequestBody SimulateOrRequestLoanPayload request) {
        return ResponseEntity.ok(loanService.simulate(
                request.lenderId(),
                request.principalAmount(),
                request.frequency(),
                request.installmentCount(),
                request.firstDueDate()
        ));
    }

    @PostMapping("/requests")
    @Operation(summary = "Submit a loan request freezing the lender's current simulated terms")
    public ResponseEntity<LoanView> requestLoan(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody SimulateOrRequestLoanPayload request
    ) {
        LoanView created = loanService.requestLoan(
                currentUser.userId(),
                request.lenderId(),
                request.principalAmount(),
                request.frequency(),
                request.installmentCount(),
                request.firstDueDate()
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PostMapping
    @Operation(summary = "Create and immediately disburse a direct loan as an approved lender (Idempotency-Key required)")
    public ResponseEntity<LoanView> createDirectLoan(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestHeader(IdempotencyService.HEADER_NAME) String idempotencyKey,
            @Valid @RequestBody CreateDirectLoanPayload request
    ) {
        IdempotencyResult<LoanView> result = loanService.createDirectLoan(
                currentUser.userId(),
                idempotencyKey,
                request.borrowerUserId(),
                request.principalAmount(),
                request.interestType(),
                request.monthlyInterestRate(),
                request.frequency(),
                request.installmentCount(),
                request.firstDueDate(),
                request.graceDays(),
                request.dailyLateFeeRate()
        );
        return ResponseEntity.status(result.status()).body(result.body());
    }

    @PostMapping("/{id}/approve")
    @Operation(summary = "Approve and disburse a PENDING_APPROVAL loan using its exact frozen terms (Idempotency-Key required)")
    public ResponseEntity<LoanView> approveLoan(
            @PathVariable UUID id,
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestHeader(IdempotencyService.HEADER_NAME) String idempotencyKey
    ) {
        IdempotencyResult<LoanView> result = loanService.approveLoan(id, currentUser.userId(), idempotencyKey);
        return ResponseEntity.status(result.status()).body(result.body());
    }

    @PostMapping("/{id}/reject")
    @Operation(summary = "Reject a PENDING_APPROVAL loan request with an optional reason")
    public ResponseEntity<LoanView> rejectLoan(
            @PathVariable UUID id,
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody(required = false) RejectLoanPayload request
    ) {
        String reason = request == null ? null : request.reason();
        return ResponseEntity.ok(loanService.rejectLoan(id, currentUser.userId(), reason));
    }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Cancel a PENDING_APPROVAL loan request")
    public ResponseEntity<LoanView> cancelLoan(
            @PathVariable UUID id,
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        return ResponseEntity.ok(loanService.cancelLoan(id, currentUser));
    }

    @GetMapping
    @Operation(summary = "List loans for the authenticated lender or borrower")
    public ResponseEntity<List<LoanView>> listLoans(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestParam(required = false) String scope
    ) {
        return ResponseEntity.ok(loanService.listLoans(currentUser, scope));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a single loan by ID")
    public ResponseEntity<LoanView> getLoan(
            @PathVariable UUID id,
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        return ResponseEntity.ok(loanService.getLoan(id, currentUser));
    }

    @GetMapping("/{id}/installments")
    @Operation(summary = "Get the installment schedule of a loan")
    public ResponseEntity<List<InstallmentView>> getInstallments(
            @PathVariable UUID id,
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        return ResponseEntity.ok(loanService.getInstallments(id, currentUser));
    }

    @GetMapping("/{id}/ledger")
    @Operation(summary = "Get the immutable append-only financial ledger of a loan")
    public ResponseEntity<List<LedgerEntryView>> getLedger(
            @PathVariable UUID id,
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        return ResponseEntity.ok(loanService.getLedger(id, currentUser));
    }

    public record SimulateOrRequestLoanPayload(
            @NotNull UUID lenderId,
            @NotNull @DecimalMin("0.01") BigDecimal principalAmount,
            @NotNull PaymentFrequency frequency,
            @Min(1) int installmentCount,
            @NotNull LocalDate firstDueDate
    ) {
    }

    public record CreateDirectLoanPayload(
            @NotNull UUID borrowerUserId,
            @NotNull @DecimalMin("0.01") BigDecimal principalAmount,
            InterestType interestType,
            @DecimalMin("0.0") BigDecimal monthlyInterestRate,
            @NotNull PaymentFrequency frequency,
            @Min(1) int installmentCount,
            @NotNull LocalDate firstDueDate,
            @Min(0) Integer graceDays,
            @DecimalMin("0.0") BigDecimal dailyLateFeeRate
    ) {
    }

    public record RejectLoanPayload(
            @Size(max = 500) String reason
    ) {
    }
}
