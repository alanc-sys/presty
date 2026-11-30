package com.presty.shared.error;

import com.presty.shared.time.BusinessClock;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GlobalExceptionHandlerTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        BusinessClock fixedClock = BusinessClock.fixed(
                Instant.parse("2026-12-15T15:00:00Z"),
                BusinessClock.BUENOS_AIRES
        );
        this.mockMvc = MockMvcBuilders.standaloneSetup(new TestController())
                .setControllerAdvice(new GlobalExceptionHandler(fixedClock))
                .build();
    }

    @Test
    void translatesBusinessRuleExceptionWithCustomPropertiesTo422ProblemDetail() throws Exception {
        mockMvc.perform(get("/test/overpayment"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.type").value("urn:presty:error:overpayment-not-allowed"))
                .andExpect(jsonPath("$.title").value("Business rule violation"))
                .andExpect(jsonPath("$.errorCode").value("OVERPAYMENT_NOT_ALLOWED"))
                .andExpect(jsonPath("$.payoffBalance").value(122000.00));
    }

    @Test
    void translatesNotFoundAndConflictAndForbiddenExceptions() throws Exception {
        mockMvc.perform(get("/test/not-found"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("LOAN_NOT_FOUND"));

        mockMvc.perform(get("/test/conflict"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("DUPLICATE_EMAIL"));

        mockMvc.perform(get("/test/forbidden"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("BORROWER_BLOCKED"));
    }

    @Test
    void translatesBeanValidationErrorsTo400WithFieldMap() throws Exception {
        mockMvc.perform(post("/test/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "", "amount": -5}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.name").exists())
                .andExpect(jsonPath("$.errors.amount").exists());
    }

    @Test
    void translatesMissingHeaderTo400() throws Exception {
        mockMvc.perform(get("/test/header"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("MISSING_HEADER"));
    }

    @RestController
    static class TestController {

        @GetMapping("/test/overpayment")
        void overpayment() {
            throw new BusinessRuleException(
                    "OVERPAYMENT_NOT_ALLOWED",
                    "Payment exceeds total remaining debt",
                    Map.of("payoffBalance", new BigDecimal("122000.00"))
            );
        }

        @GetMapping("/test/not-found")
        void notFound() {
            throw new ResourceNotFoundException("LOAN_NOT_FOUND", "Loan does not exist");
        }

        @GetMapping("/test/conflict")
        void conflict() {
            throw new ConflictException("DUPLICATE_EMAIL", "Email is already registered");
        }

        @GetMapping("/test/forbidden")
        void forbidden() {
            throw new ForbiddenOperationException("BORROWER_BLOCKED", "Borrower is blocked by lender");
        }

        @PostMapping("/test/validate")
        void validate(@Valid @RequestBody SampleRequest request) {
        }

        @GetMapping("/test/header")
        void header(@RequestHeader("Idempotency-Key") String key) {
        }
    }

    record SampleRequest(
            @NotBlank String name,
            @Positive BigDecimal amount
    ) {
    }
}
