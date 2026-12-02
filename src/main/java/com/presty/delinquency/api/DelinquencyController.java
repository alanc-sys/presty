package com.presty.delinquency.api;

import com.presty.delinquency.DelinquencyRunResult;
import com.presty.delinquency.LateFeeWaiverView;
import com.presty.delinquency.application.DelinquencyService;
import com.presty.identity.AuthenticatedUser;
import com.presty.shared.idempotency.IdempotencyResult;
import com.presty.shared.idempotency.IdempotencyService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Delinquency & Late Fees", description = "Idempotent daily late-fee accrual execution and manual lender waivers")
public class DelinquencyController {

    private final DelinquencyService delinquencyService;

    public DelinquencyController(DelinquencyService delinquencyService) {
        this.delinquencyService = delinquencyService;
    }

    @PostMapping("/loans/{id}/installments/{instId}/waive-late-fee")
    @Operation(summary = "Manually waive accrued late fee on an installment (Idempotency-Key required)")
    public ResponseEntity<LateFeeWaiverView> waiveLateFee(
            @PathVariable UUID id,
            @PathVariable UUID instId,
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestHeader(IdempotencyService.HEADER_NAME) String idempotencyKey,
            @Valid @RequestBody WaiveLateFeePayload request
    ) {
        IdempotencyResult<LateFeeWaiverView> result = delinquencyService.waiveLateFee(
                id,
                instId,
                currentUser.userId(),
                idempotencyKey,
                request.amount(),
                request.reason()
        );
        return ResponseEntity.status(result.status()).body(result.body());
    }

    @PostMapping("/admin/delinquency/run")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Trigger idempotent daily late-fee accrual run for a specific calendar date (defaults to today Buenos Aires)")
    public ResponseEntity<DelinquencyRunResult> triggerAccrualRun(
            @RequestParam(required = false) LocalDate runDate
    ) {
        return ResponseEntity.ok(delinquencyService.accrueDailyLateFees(runDate));
    }

    public record WaiveLateFeePayload(
            @NotNull @DecimalMin("0.01") BigDecimal amount,
            @NotBlank @Size(max = 500) String reason
    ) {
    }
}
