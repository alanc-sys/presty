package com.presty.payment.api;

import com.presty.identity.AuthenticatedUser;
import com.presty.payment.PaymentMethod;
import com.presty.payment.PaymentView;
import com.presty.payment.ReceiptAnalysisView;
import com.presty.payment.application.PaymentService;
import com.presty.shared.idempotency.IdempotencyResult;
import com.presty.shared.idempotency.IdempotencyService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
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
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Payments & Waterfall", description = "Payment reporting, waterfall confirmation, LIFO reversals, and async OCR receipt analysis")
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping("/loans/{id}/payments/report")
    @Operation(summary = "Report a payment as a borrower (enters PENDING_VERIFICATION)")
    public ResponseEntity<PaymentView> reportPayment(
            @PathVariable UUID id,
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody PaymentPayload request
    ) {
        PaymentView created = paymentService.reportPayment(
                id,
                currentUser.userId(),
                request.amount(),
                request.method(),
                request.referenceCode(),
                request.receiptFileKey(),
                request.paymentDate()
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PostMapping("/loans/{id}/payments")
    @Operation(summary = "Record and immediately confirm a direct payment as a lender (Idempotency-Key required)")
    public ResponseEntity<PaymentView> recordDirectPayment(
            @PathVariable UUID id,
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestHeader(IdempotencyService.HEADER_NAME) String idempotencyKey,
            @Valid @RequestBody PaymentPayload request
    ) {
        IdempotencyResult<PaymentView> result = paymentService.recordDirectPayment(
                id,
                currentUser.userId(),
                idempotencyKey,
                request.amount(),
                request.method(),
                request.referenceCode(),
                request.receiptFileKey(),
                request.paymentDate()
        );
        return ResponseEntity.status(result.status()).body(result.body());
    }

    @PostMapping("/payments/{id}/confirm")
    @Operation(summary = "Confirm a PENDING_VERIFICATION payment and apply waterfall allocation (Idempotency-Key required)")
    public ResponseEntity<PaymentView> confirmPayment(
            @PathVariable UUID id,
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestHeader(IdempotencyService.HEADER_NAME) String idempotencyKey
    ) {
        IdempotencyResult<PaymentView> result = paymentService.confirmPayment(id, currentUser.userId(), idempotencyKey);
        return ResponseEntity.status(result.status()).body(result.body());
    }

    @PostMapping("/payments/{id}/reject")
    @Operation(summary = "Reject a PENDING_VERIFICATION payment report")
    public ResponseEntity<PaymentView> rejectPayment(
            @PathVariable UUID id,
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody ReasonPayload request
    ) {
        return ResponseEntity.ok(paymentService.rejectPayment(id, currentUser.userId(), request.reason()));
    }

    @PostMapping("/payments/{id}/reverse")
    @Operation(summary = "Reverse the latest CONFIRMED payment of a loan in strict LIFO order (Idempotency-Key required)")
    public ResponseEntity<PaymentView> reversePayment(
            @PathVariable UUID id,
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestHeader(IdempotencyService.HEADER_NAME) String idempotencyKey,
            @Valid @RequestBody ReasonPayload request
    ) {
        IdempotencyResult<PaymentView> result = paymentService.reversePayment(
                id,
                currentUser.userId(),
                idempotencyKey,
                request.reason()
        );
        return ResponseEntity.status(result.status()).body(result.body());
    }

    @GetMapping("/payments/{id}/receipt-analysis")
    @Operation(summary = "Retrieve async AI OCR receipt analysis status and flags for a reported payment")
    public ResponseEntity<ReceiptAnalysisView> getReceiptAnalysis(
            @PathVariable UUID id,
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        return ResponseEntity.ok(paymentService.getReceiptAnalysis(id, currentUser));
    }

    public record PaymentPayload(
            @NotNull @DecimalMin("0.01") BigDecimal amount,
            @NotNull PaymentMethod method,
            @Size(max = 120) String referenceCode,
            @Size(max = 255) String receiptFileKey,
            LocalDate paymentDate
    ) {
    }

    public record ReasonPayload(
            @NotBlank @Size(max = 500) String reason
    ) {
    }
}
