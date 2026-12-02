package com.presty.payment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.presty.ledger.LedgerFacade;
import com.presty.loan.InstallmentView;
import com.presty.loan.LoanFacade;
import com.presty.payment.application.PaymentService;
import com.presty.shared.money.MoneyUtils;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@ActiveProfiles("test")
class PaymentAndDelinquencyIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private LedgerFacade ledgerFacade;

    @Autowired
    private LoanFacade loanFacade;

    @Autowired
    private PaymentService paymentService;

    @Test
    void executesLateFeeAccrualWaiverWaterfallOverpayment422LifoReversalAndLedgerReconciliation() throws Exception {
        String adminToken = loginAndGetAccessToken("admin@presty.test", "TestAdmin1234!");
        LoanFixture fixture = createDisbursedTwoInstallmentLoan(adminToken);

        // 1. Run daily delinquency job twice for (firstDueDate + 3 days, past 2 grace days) -> strictly idempotent
        LocalDate overdueRunDate = fixture.firstDueDate().plusDays(3);

        mockMvc.perform(post("/api/v1/admin/delinquency/run")
                        .param("runDate", overdueRunDate.toString())
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accrualsCreated").value(1))
                .andExpect(jsonPath("$.totalAccruedAmount").value(600.00));

        // Second run on the exact same date must create 0 new accruals
        mockMvc.perform(post("/api/v1/admin/delinquency/run")
                        .param("runDate", overdueRunDate.toString())
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accrualsCreated").value(0))
                .andExpect(jsonPath("$.totalAccruedAmount").value(0));

        // 2. Lender manually waives 200 ARS of late fee (leaving 400 ARS unpaid late fee)
        mockMvc.perform(post("/api/v1/loans/" + fixture.loanId() + "/installments/" + fixture.firstInstallmentId() + "/waive-late-fee")
                        .header(HttpHeaders.AUTHORIZATION, bearer(fixture.lender().accessToken()))
                        .header("Idempotency-Key", "waive-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"amount": 200.00, "reason": "Buen historial previo"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.waivedAmount").value(200.00));

        // Total payoff balance is now 120,000 + 600 - 200 = 120,400.00 ARS
        assertLedgerMatchesInstallments(fixture.loanId(), new BigDecimal("120400.00"));

        // 3. Overpayment > 120,400.00 is rejected with HTTP 422 reporting exact payoffBalance
        mockMvc.perform(post("/api/v1/loans/" + fixture.loanId() + "/payments")
                        .header(HttpHeaders.AUTHORIZATION, bearer(fixture.lender().accessToken()))
                        .header("Idempotency-Key", "overpay-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "amount": 130000.00,
                                  "method": "TRANSFER",
                                  "referenceCode": "TRF-OVER"
                                }
                                """))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("OVERPAYMENT_NOT_ALLOWED"))
                .andExpect(jsonPath("$.payoffBalance").value(120400.00));

        // 4. Borrower reports payment #1 (70,000 ARS) with receiptFileKey -> PENDING_VERIFICATION + OCR PENDING
        MvcResult reportRes = mockMvc.perform(post("/api/v1/loans/" + fixture.loanId() + "/payments/report")
                        .header(HttpHeaders.AUTHORIZATION, bearer(fixture.borrower().accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "amount": 70000.00,
                                  "method": "TRANSFER",
                                  "referenceCode": "TRF-001",
                                  "receiptFileKey": "receipts/trf-001.png"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_VERIFICATION"))
                .andReturn();
        String payment1Id = objectMapper.readTree(reportRes.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(get("/api/v1/payments/" + payment1Id + "/receipt-analysis")
                        .header(HttpHeaders.AUTHORIZATION, bearer(fixture.lender().accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"));

        // 5. Lender confirms payment #1 with Idempotency-Key (and retries identically)
        String confirmKey = "confirm-p1-" + UUID.randomUUID();
        mockMvc.perform(post("/api/v1/payments/" + payment1Id + "/confirm")
                        .header(HttpHeaders.AUTHORIZATION, bearer(fixture.lender().accessToken()))
                        .header("Idempotency-Key", confirmKey))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.allocations.length()").value(2))
                .andExpect(jsonPath("$.allocations[0].lateFeeApplied").value(400.00))
                .andExpect(jsonPath("$.allocations[0].interestApplied").value(10000.00))
                .andExpect(jsonPath("$.allocations[0].principalApplied").value(50000.00))
                .andExpect(jsonPath("$.allocations[1].interestApplied").value(9600.00));

        // Idempotent retry does not double-apply
        mockMvc.perform(post("/api/v1/payments/" + payment1Id + "/confirm")
                        .header(HttpHeaders.AUTHORIZATION, bearer(fixture.lender().accessToken()))
                        .header("Idempotency-Key", confirmKey))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

        assertLedgerMatchesInstallments(fixture.loanId(), new BigDecimal("50400.00"));

        // 6. Lender records direct payment #2 for exact remaining payoff (50,400 ARS) -> Loan PAID_OFF
        MvcResult pay2Res = mockMvc.perform(post("/api/v1/loans/" + fixture.loanId() + "/payments")
                        .header(HttpHeaders.AUTHORIZATION, bearer(fixture.lender().accessToken()))
                        .header("Idempotency-Key", "pay2-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "amount": 50400.00,
                                  "method": "CASH",
                                  "referenceCode": "CASH-FINAL"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andReturn();
        String payment2Id = objectMapper.readTree(pay2Res.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(get("/api/v1/loans/" + fixture.loanId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(fixture.lender().accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAID_OFF"));

        assertLedgerMatchesInstallments(fixture.loanId(), MoneyUtils.ZERO);

        // 7. Strict LIFO reversal: attempting to reverse payment #1 while payment #2 is CONFIRMED fails with 422
        mockMvc.perform(post("/api/v1/payments/" + payment1Id + "/reverse")
                        .header(HttpHeaders.AUTHORIZATION, bearer(fixture.lender().accessToken()))
                        .header("Idempotency-Key", "rev-p1-fail-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"reason": "Wrong order attempt"}
                                """))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("LIFO_REVERSAL_REQUIRED"))
                .andExpect(jsonPath("$.latestConfirmedPaymentId").value(payment2Id));

        // 8. Reversing latest confirmed payment #2 succeeds, restores loan from PAID_OFF to ACTIVE, and reconciles ledger
        mockMvc.perform(post("/api/v1/payments/" + payment2Id + "/reverse")
                        .header(HttpHeaders.AUTHORIZATION, bearer(fixture.lender().accessToken()))
                        .header("Idempotency-Key", "rev-p2-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"reason": "Transfer bounced"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REVERSED"));

        mockMvc.perform(get("/api/v1/loans/" + fixture.loanId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(fixture.lender().accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        assertLedgerMatchesInstallments(fixture.loanId(), new BigDecimal("50400.00"));
    }

    @Test
    void serializesConcurrentPaymentsOnSameLoanUsingPessimisticForUpdateLock() throws Exception {
        String adminToken = loginAndGetAccessToken("admin@presty.test", "TestAdmin1234!");
        LoanFixture fixture = createDisbursedTwoInstallmentLoan(adminToken);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);

        try {
            Future<PaymentView> f1 = pool.submit(() -> {
                ready.countDown();
                start.await();
                return paymentService.recordDirectPayment(
                        fixture.loanId(),
                        fixture.lender().userId(),
                        "concurrent-1-" + UUID.randomUUID(),
                        new BigDecimal("30000.00"),
                        PaymentMethod.TRANSFER,
                        "CONC-1",
                        null,
                        LocalDate.now()
                ).body();
            });

            Future<PaymentView> f2 = pool.submit(() -> {
                ready.countDown();
                start.await();
                return paymentService.recordDirectPayment(
                        fixture.loanId(),
                        fixture.lender().userId(),
                        "concurrent-2-" + UUID.randomUUID(),
                        new BigDecimal("40000.00"),
                        PaymentMethod.TRANSFER,
                        "CONC-2",
                        null,
                        LocalDate.now()
                ).body();
            });

            ready.await();
            start.countDown();

            PaymentView p1 = f1.get();
            PaymentView p2 = f2.get();
            assertThat(p1.status()).isEqualTo(PaymentStatus.CONFIRMED);
            assertThat(p2.status()).isEqualTo(PaymentStatus.CONFIRMED);
        } finally {
            pool.shutdownNow();
        }

        // 120,000 - (30,000 + 40,000) = 50,000.00 exact reconciled balance
        assertLedgerMatchesInstallments(fixture.loanId(), new BigDecimal("50000.00"));
    }

    private void assertLedgerMatchesInstallments(UUID loanId, BigDecimal expectedBalance) {
        BigDecimal ledgerBalance = ledgerFacade.getCurrentBalance(loanId);
        List<InstallmentView> installments = loanFacade.getInstallmentsForLoan(loanId);
        BigDecimal installmentsRemaining = MoneyUtils.sum(
                installments.stream().map(InstallmentView::totalRemaining).toList()
        );
        assertThat(ledgerBalance).isEqualTo(expectedBalance);
        assertThat(installmentsRemaining).isEqualTo(expectedBalance);
    }

    private LoanFixture createDisbursedTwoInstallmentLoan(String adminToken) throws Exception {
        RegisteredUser lender = registerUser("pay-lender-" + UUID.randomUUID() + "@presty.test", "Pay Lender");
        mockMvc.perform(post("/api/v1/admin/lenders")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"userId": "%s", "displayName": "Pay Lender", "acceptsPublicRequests": false}
                                """.formatted(lender.userId())))
                .andExpect(status().isCreated());

        RegisteredUser borrower = registerUser("pay-borrower-" + UUID.randomUUID() + "@presty.test", "Pay Borrower");
        mockMvc.perform(post("/api/v1/lender/borrowers")
                        .header(HttpHeaders.AUTHORIZATION, bearer(lender.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "%s", "activateImmediately": true}
                                """.formatted(borrower.email())))
                .andExpect(status().isCreated());

        LocalDate firstDueDate = LocalDate.now();
        MvcResult loanRes = mockMvc.perform(post("/api/v1/loans")
                        .header(HttpHeaders.AUTHORIZATION, bearer(lender.accessToken()))
                        .header("Idempotency-Key", "loan-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "borrowerUserId": "%s",
                                  "principalAmount": 100000.00,
                                  "interestType": "FLAT_SIMPLE",
                                  "monthlyInterestRate": 0.10,
                                  "frequency": "MONTHLY",
                                  "installmentCount": 2,
                                  "firstDueDate": "%s",
                                  "graceDays": 2,
                                  "dailyLateFeeRate": 0.01
                                }
                                """.formatted(borrower.userId(), firstDueDate)))
                .andExpect(status().isCreated())
                .andReturn();

        UUID loanId = UUID.fromString(objectMapper.readTree(loanRes.getResponse().getContentAsString()).get("id").asText());
        List<InstallmentView> installments = loanFacade.getInstallmentsForLoan(loanId);
        return new LoanFixture(loanId, installments.get(0).id(), firstDueDate, lender, borrower);
    }

    private RegisteredUser registerUser(String email, String fullName) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "%s", "password": "Password123!", "fullName": "%s"}
                                """.formatted(email, fullName)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return new RegisteredUser(
                UUID.fromString(json.get("user").get("id").asText()),
                email,
                json.get("accessToken").asText()
        );
    }

    private String loginAndGetAccessToken(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "%s", "password": "%s"}
                                """.formatted(email, password)))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("accessToken").asText();
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    private record RegisteredUser(UUID userId, String email, String accessToken) {
    }

    private record LoanFixture(
            UUID loanId,
            UUID firstInstallmentId,
            LocalDate firstDueDate,
            RegisteredUser lender,
            RegisteredUser borrower
    ) {
    }
}
