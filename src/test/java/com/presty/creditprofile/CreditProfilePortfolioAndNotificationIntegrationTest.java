package com.presty.creditprofile;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.presty.creditprofile.domain.BcraCreditReport;
import com.presty.creditprofile.persistence.BcraCreditReportRepository;
import com.presty.loan.InstallmentView;
import com.presty.loan.LoanFacade;
import com.presty.notification.NotificationChannel;
import com.presty.notification.NotificationDeliveryView;
import com.presty.notification.NotificationFacade;
import com.presty.notification.NotificationRequestedEvent;
import com.presty.notification.NotificationStatus;
import com.presty.shared.time.BusinessClock;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@ActiveProfiles("test")
class CreditProfilePortfolioAndNotificationIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private LoanFacade loanFacade;

    @Autowired
    private BcraCreditReportRepository bcraRepository;

    @Autowired
    private NotificationFacade notificationFacade;

    @Autowired
    private ApplicationEventPublisher eventPublisher;

    @Autowired
    private BusinessClock clock;

    @Test
    void enforcesCreditProfilePrivacyCrossLenderScoringBcraCacheAndLenderScopedPortfolio() throws Exception {
        String adminToken = loginAndGetAccessToken("admin@presty.test", "TestAdmin1234!");

        RegisteredUser lenderA = registerUser("cp-lender-a-" + UUID.randomUUID() + "@presty.test", "Lender Alpha");
        RegisteredUser lenderB = registerUser("cp-lender-b-" + UUID.randomUUID() + "@presty.test", "Lender Beta");
        RegisteredUser borrower = registerUser("cp-borrower-" + UUID.randomUUID() + "@presty.test", "Maria Gomez");

        createApprovedLender(adminToken, lenderA, "Lender Alpha");
        createApprovedLender(adminToken, lenderB, "Lender Beta");

        // Borrower completes reusable identity profile with CUIL and phone
        mockMvc.perform(put("/api/v1/profile/identity")
                        .header(HttpHeaders.AUTHORIZATION, bearer(borrower.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "Maria Gomez",
                                  "documentType": "CUIL",
                                  "documentNumber": "27-35111222-4",
                                  "phone": "+5491144445555",
                                  "address": "Av. Santa Fe 1500, CABA",
                                  "documentFileKey": "docs/maria-dni.jpg"
                                }
                                """))
                .andExpect(status().isOk());

        // 1. Unrelated Lender B MUST receive 403 CREDIT_PROFILE_ACCESS_DENIED
        mockMvc.perform(get("/api/v1/credit-profiles/" + borrower.userId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(lenderB.accessToken())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("CREDIT_PROFILE_ACCESS_DENIED"));

        // 2. Borrower views own profile (/me): base score 500, BCRA degrades gracefully to UNAVAILABLE (disabled in test)
        mockMvc.perform(get("/api/v1/credit-profiles/me")
                        .header(HttpHeaders.AUTHORIZATION, bearer(borrower.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.internalScore").value(500))
                .andExpect(jsonPath("$.riskBand").value("FAIR"))
                .andExpect(jsonPath("$.totalLoans").value(0))
                .andExpect(jsonPath("$.bcraReport.fetchStatus").value("UNAVAILABLE"))
                .andExpect(jsonPath("$.bcraReport.cuitCuil").value("27-35111222-4"));

        // 3. Lender A links borrower and disburses Loan #1 (100,000 ARS, 10% flat, 2 monthly -> 120,000 total)
        linkBorrowerDirect(lenderA, borrower);
        LocalDate today = clock.today();

        UUID loan1Id = createDirectLoan(lenderA, borrower, "100000.00", today.plusDays(15), 2, "0.01");

        // Pay Loan #1 completely on time (120,000 ARS) -> 2 on-time installments (+30) + 1 paid-off loan (+40) = 570
        mockMvc.perform(post("/api/v1/loans/" + loan1Id + "/payments")
                        .header(HttpHeaders.AUTHORIZATION, bearer(lenderA.accessToken()))
                        .header("Idempotency-Key", "pay-loan1-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "amount": 120000.00,
                                  "method": "TRANSFER",
                                  "referenceCode": "TRF-FULL-1",
                                  "paymentDate": "%s"
                                }
                                """.formatted(today)))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/credit-profiles/" + borrower.userId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(lenderA.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.internalScore").value(570))
                .andExpect(jsonPath("$.onTimeInstallmentsBonus").value(30))
                .andExpect(jsonPath("$.paidOffLoansBonus").value(40))
                .andExpect(jsonPath("$.paidOffLoans").value(1))
                .andExpect(jsonPath("$.onTimePaymentRatio").value(1.0));

        // 4. Lender A disburses Loan #2 (50,000 ARS, 10% flat, 2 monthly -> 60,000 expected, firstDueDate = today)
        UUID loan2Id = createDirectLoan(lenderA, borrower, "50000.00", today, 2, "0.01");
        List<InstallmentView> loan2Installments = loanFacade.getInstallmentsForLoan(loan2Id);
        assertThat(loan2Installments).hasSize(2);

        // Run delinquency job for today + 3 days (past 2 grace days) -> 1% of 30,000 = 300.00 ARS late fee, Loan #2 becomes DELINQUENT
        mockMvc.perform(post("/api/v1/admin/delinquency/run")
                        .param("runDate", today.plusDays(3).toString())
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accrualsCreated").value(1))
                .andExpect(jsonPath("$.totalAccruedAmount").value(300.00));

        // Lender A blocks borrower locally (-150 penalty)
        mockMvc.perform(patch("/api/v1/lender/borrowers/" + borrower.userId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(lenderA.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"blocked": true, "blockedReason": "Mora activa"}
                                """))
                .andExpect(status().isOk());

        // 5. Link Lender B to borrower -> Lender B now gets 200 and sees cross-lender history WITHOUT Lender A identity
        linkBorrowerDirect(lenderB, borrower);

        // Expected score: 500 + 30 + 40 - 35 (1 active overdue installment) - 150 (1 block) = 385 (RISKY)
        MvcResult crossLenderRes = mockMvc.perform(get("/api/v1/credit-profiles/" + borrower.userId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(lenderB.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.internalScore").value(385))
                .andExpect(jsonPath("$.riskBand").value("RISKY"))
                .andExpect(jsonPath("$.totalLoans").value(2))
                .andExpect(jsonPath("$.activeLoans").value(1))
                .andExpect(jsonPath("$.paidOffLoans").value(1))
                .andExpect(jsonPath("$.delinquentLoans").value(1))
                .andExpect(jsonPath("$.activeOverdueInstallments").value(1))
                .andExpect(jsonPath("$.activeLenderBlocks").value(1))
                .andReturn();

        assertThat(crossLenderRes.getResponse().getContentAsString())
                .doesNotContain("Lender Alpha")
                .doesNotContain(lenderA.userId().toString());

        // 6. Cached BCRA report is returned cleanly without modifying internalScore (still 385)
        Instant now = clock.now();
        bcraRepository.save(new BcraCreditReport(
                UUID.randomUUID(),
                borrower.userId(),
                "27-35111222-4",
                2,
                new BigDecimal("450.50"),
                1,
                3,
                "{\"situacion\":2}",
                BcraFetchStatus.SUCCESS,
                null,
                now,
                now.plus(Duration.ofHours(24))
        ));

        mockMvc.perform(get("/api/v1/credit-profiles/me")
                        .header(HttpHeaders.AUTHORIZATION, bearer(borrower.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.internalScore").value(385))
                .andExpect(jsonPath("$.bcraReport.fetchStatus").value("SUCCESS"))
                .andExpect(jsonPath("$.bcraReport.cached").value(true))
                .andExpect(jsonPath("$.bcraReport.worstSituation").value(2))
                .andExpect(jsonPath("$.bcraReport.totalDebtThousands").value(450.50))
                .andExpect(jsonPath("$.bcraReport.bouncedChecksCount").value(1))
                .andExpect(jsonPath("$.bcraReport.entitiesCount").value(3));

        // 7. Portfolio summary for Lender A reconciles exact BigDecimal totals against the ledger
        // Deployed: 100,000 + 50,000 = 150,000 | Recovered: 100,000 | Outstanding: 50,000
        // Interest expected: 20,000 + 10,000 = 30,000 | Collected: 20,000 | Outstanding: 10,000
        // Late fees accrued: 300 | Receivable: 50,000 + 10,000 + 300 = 60,300
        // Overdue installment #1 of Loan #2: 25,000 + 5,000 + 300 = 30,300
        mockMvc.perform(get("/api/v1/portfolio/summary")
                        .header(HttpHeaders.AUTHORIZATION, bearer(lenderA.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currency").value("ARS"))
                .andExpect(jsonPath("$.totalLoans").value(2))
                .andExpect(jsonPath("$.paidOffLoans").value(1))
                .andExpect(jsonPath("$.delinquentLoans").value(1))
                .andExpect(jsonPath("$.activeLoans").value(0))
                .andExpect(jsonPath("$.totalPrincipalDeployed").value(150000.00))
                .andExpect(jsonPath("$.totalPrincipalRecovered").value(100000.00))
                .andExpect(jsonPath("$.totalPrincipalOutstanding").value(50000.00))
                .andExpect(jsonPath("$.totalInterestExpected").value(30000.00))
                .andExpect(jsonPath("$.totalInterestCollected").value(20000.00))
                .andExpect(jsonPath("$.totalInterestOutstanding").value(10000.00))
                .andExpect(jsonPath("$.totalLateFeesAccrued").value(300.00))
                .andExpect(jsonPath("$.totalLateFeesCollected").value(0.00))
                .andExpect(jsonPath("$.totalLateFeesWaived").value(0.00))
                .andExpect(jsonPath("$.totalLateFeesOutstanding").value(300.00))
                .andExpect(jsonPath("$.totalReceivableBalance").value(60300.00))
                .andExpect(jsonPath("$.overdueAmount").value(30300.00))
                .andExpect(jsonPath("$.overdueInstallmentsCount").value(1));

        // 8. Portfolio summary for Lender B is strictly isolated (0 loans, 0.00 everywhere)
        mockMvc.perform(get("/api/v1/portfolio/summary")
                        .header(HttpHeaders.AUTHORIZATION, bearer(lenderB.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalLoans").value(0))
                .andExpect(jsonPath("$.totalPrincipalDeployed").value(0.00))
                .andExpect(jsonPath("$.totalReceivableBalance").value(0.00));

        // 9. Borrower cannot access lender portfolio endpoints (403)
        mockMvc.perform(get("/api/v1/portfolio/summary")
                        .header(HttpHeaders.AUTHORIZATION, bearer(borrower.accessToken())))
                .andExpect(status().isForbidden());

        // 10. Upcoming due installments for Lender A (days=45 catches both overdue #1 and upcoming #2)
        mockMvc.perform(get("/api/v1/portfolio/upcoming-due")
                        .param("days", "45")
                        .header(HttpHeaders.AUTHORIZATION, bearer(lenderA.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].borrowerFullName").value("Maria Gomez"))
                .andExpect(jsonPath("$[0].borrowerPhone").value("+5491144445555"))
                .andExpect(jsonPath("$[0].overdue").value(true))
                .andExpect(jsonPath("$[0].totalRemaining").value(30300.00))
                .andExpect(jsonPath("$[1].overdue").value(false))
                .andExpect(jsonPath("$[1].totalRemaining").value(30000.00));

        // Invalid window (> 90 days) returns 422
        mockMvc.perform(get("/api/v1/portfolio/upcoming-due")
                        .param("days", "120")
                        .header(HttpHeaders.AUTHORIZATION, bearer(lenderA.accessToken())))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("INVALID_PORTFOLIO_WINDOW"));
    }

    @Test
    void dispatchesNotificationsIdempotentlyAndHandlesAsyncDomainEvents() throws Exception {
        RegisteredUser user = registerUser("notif-user-" + UUID.randomUUID() + "@presty.test", "Carlos Ruiz");

        String dedupKey = "payment-confirmed:" + UUID.randomUUID() + ":email";
        NotificationRequestedEvent event = new NotificationRequestedEvent(
                user.userId(),
                NotificationChannel.EMAIL,
                "PAYMENT_CONFIRMED",
                dedupKey,
                Map.of("amount", "25000.00", "currency", "ARS")
        );

        // Dispatch twice with the same deduplicationKey -> strictly 1 persisted row (SKIPPED in test profile)
        NotificationDeliveryView first = notificationFacade.dispatch(event);
        NotificationDeliveryView second = notificationFacade.dispatch(event);

        assertThat(first.status()).isEqualTo(NotificationStatus.SKIPPED);
        assertThat(first.destination()).isEqualTo(user.email());
        assertThat(second.id()).isEqualTo(first.id());
        assertThat(notificationFacade.findByRecipientUserId(user.userId())).hasSize(1);

        // Publish async domain event -> persisted asynchronously via @Async @TransactionalEventListener
        String asyncKey = "async-reminder:" + UUID.randomUUID() + ":email";
        eventPublisher.publishEvent(new NotificationRequestedEvent(
                user.userId(),
                NotificationChannel.EMAIL,
                "UPCOMING_DUE_REMINDER",
                asyncKey,
                Map.of("daysUntilDue", 3)
        ));

        NotificationDeliveryView asyncDelivery = awaitDelivery(asyncKey);
        assertThat(asyncDelivery).isNotNull();
        assertThat(asyncDelivery.eventType()).isEqualTo("UPCOMING_DUE_REMINDER");
        assertThat(asyncDelivery.status()).isEqualTo(NotificationStatus.SKIPPED);
    }

    private NotificationDeliveryView awaitDelivery(String deduplicationKey) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 5000L;
        while (System.currentTimeMillis() < deadline) {
            var found = notificationFacade.findByDeduplicationKey(deduplicationKey);
            if (found.isPresent()) {
                return found.get();
            }
            Thread.sleep(50L);
        }
        return null;
    }

    private void createApprovedLender(String adminToken, RegisteredUser lender, String displayName) throws Exception {
        mockMvc.perform(post("/api/v1/admin/lenders")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"userId": "%s", "displayName": "%s", "acceptsPublicRequests": false}
                                """.formatted(lender.userId(), displayName)))
                .andExpect(status().isCreated());
    }

    private void linkBorrowerDirect(RegisteredUser lender, RegisteredUser borrower) throws Exception {
        mockMvc.perform(post("/api/v1/lender/borrowers")
                        .header(HttpHeaders.AUTHORIZATION, bearer(lender.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "%s", "activateImmediately": true}
                                """.formatted(borrower.email())))
                .andExpect(status().isCreated());
    }

    private UUID createDirectLoan(
            RegisteredUser lender,
            RegisteredUser borrower,
            String principalAmount,
            LocalDate firstDueDate,
            int graceDays,
            String dailyLateFeeRate
    ) throws Exception {
        MvcResult loanRes = mockMvc.perform(post("/api/v1/loans")
                        .header(HttpHeaders.AUTHORIZATION, bearer(lender.accessToken()))
                        .header("Idempotency-Key", "loan-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "borrowerUserId": "%s",
                                  "principalAmount": %s,
                                  "interestType": "FLAT_SIMPLE",
                                  "monthlyInterestRate": 0.10,
                                  "frequency": "MONTHLY",
                                  "installmentCount": 2,
                                  "firstDueDate": "%s",
                                  "graceDays": %d,
                                  "dailyLateFeeRate": %s
                                }
                                """.formatted(borrower.userId(), principalAmount, firstDueDate, graceDays, dailyLateFeeRate)))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(loanRes.getResponse().getContentAsString()).get("id").asText());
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
}
