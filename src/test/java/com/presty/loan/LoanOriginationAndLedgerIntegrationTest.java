package com.presty.loan;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@ActiveProfiles("test")
class LoanOriginationAndLedgerIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void enforcesFrozenSnapshotApprovalIdempotencyCreditLimitAndLedgerReconciliation() throws Exception {
        String adminToken = loginAndGetAccessToken("admin@presty.test", "TestAdmin1234!");

        // Create approved lender with 10% monthly FLAT_SIMPLE settings
        RegisteredUser lenderUser = registerUser("loan-lender-" + UUID.randomUUID() + "@presty.test", "Presty Lender");
        MvcResult lenderRes = mockMvc.perform(post("/api/v1/admin/lenders")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userId": "%s",
                                  "displayName": "Presty Lender",
                                  "acceptsPublicRequests": true
                                }
                                """.formatted(lenderUser.userId())))
                .andExpect(status().isCreated())
                .andReturn();
        String lenderId = objectMapper.readTree(lenderRes.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(put("/api/v1/lender/settings")
                        .header(HttpHeaders.AUTHORIZATION, bearer(lenderUser.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "defaultInterestType": "FLAT_SIMPLE",
                                  "defaultMonthlyInterestRate": 0.10,
                                  "allowedFrequencies": ["WEEKLY", "BIWEEKLY", "MONTHLY"],
                                  "minAmount": 10000.00,
                                  "maxAmount": 500000.00,
                                  "minInstallments": 1,
                                  "maxInstallments": 12,
                                  "defaultGraceDays": 2,
                                  "defaultDailyLateFeeRate": 0.01,
                                  "acceptsPublicRequests": true
                                }
                                """))
                .andExpect(status().isOk());

        RegisteredUser borrower = registerUser("loan-borrower-" + UUID.randomUUID() + "@presty.test", "Lucas Romero");
        RegisteredUser outsider = registerUser("loan-outsider-" + UUID.randomUUID() + "@presty.test", "Outsider User");
        LocalDate firstDueDate = LocalDate.now().plusDays(30);

        // 1. Unverified borrower cannot request a loan (403)
        mockMvc.perform(post("/api/v1/loans/requests")
                        .header(HttpHeaders.AUTHORIZATION, bearer(borrower.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "lenderId": "%s",
                                  "principalAmount": 100000.00,
                                  "frequency": "MONTHLY",
                                  "installmentCount": 4,
                                  "firstDueDate": "%s"
                                }
                                """.formatted(lenderId, firstDueDate)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("BORROWER_NOT_VERIFIED_WITH_LENDER"));

        // Verify borrower directly with a 120,000 ARS credit limit
        mockMvc.perform(post("/api/v1/lender/borrowers")
                        .header(HttpHeaders.AUTHORIZATION, bearer(lenderUser.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "%s",
                                  "activateImmediately": true,
                                  "creditLimit": 120000.00
                                }
                                """.formatted(borrower.email())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        // 2. Simulate loan -> 100k at 10% FLAT_SIMPLE for 4 monthly installments = 140k expected
        mockMvc.perform(post("/api/v1/loans/simulate")
                        .header(HttpHeaders.AUTHORIZATION, bearer(borrower.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "lenderId": "%s",
                                  "principalAmount": 100000.00,
                                  "frequency": "MONTHLY",
                                  "installmentCount": 4,
                                  "firstDueDate": "%s"
                                }
                                """.formatted(lenderId, firstDueDate)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalInterestExpected").value(40000.00))
                .andExpect(jsonPath("$.totalAmountExpected").value(140000.00))
                .andExpect(jsonPath("$.installments.length()").value(4));

        // 3. Submit frozen loan request -> PENDING_APPROVAL
        MvcResult requestRes = mockMvc.perform(post("/api/v1/loans/requests")
                        .header(HttpHeaders.AUTHORIZATION, bearer(borrower.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "lenderId": "%s",
                                  "principalAmount": 100000.00,
                                  "frequency": "MONTHLY",
                                  "installmentCount": 4,
                                  "firstDueDate": "%s"
                                }
                                """.formatted(lenderId, firstDueDate)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
                .andExpect(jsonPath("$.totalAmountExpected").value(140000.00))
                .andReturn();
        String loanId = objectMapper.readTree(requestRes.getResponse().getContentAsString()).get("id").asText();

        // 4. Lender raises default rate from 10% to 25% AFTER borrower requested -> approval MUST keep frozen 10%
        mockMvc.perform(put("/api/v1/lender/settings")
                        .header(HttpHeaders.AUTHORIZATION, bearer(lenderUser.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "defaultInterestType": "FLAT_SIMPLE",
                                  "defaultMonthlyInterestRate": 0.25,
                                  "allowedFrequencies": ["WEEKLY", "BIWEEKLY", "MONTHLY"],
                                  "minAmount": 10000.00,
                                  "maxAmount": 500000.00,
                                  "minInstallments": 1,
                                  "maxInstallments": 12,
                                  "defaultGraceDays": 2,
                                  "defaultDailyLateFeeRate": 0.01,
                                  "acceptsPublicRequests": true
                                }
                                """))
                .andExpect(status().isOk());

        String approveKey = "approve-" + UUID.randomUUID();
        mockMvc.perform(post("/api/v1/loans/" + loanId + "/approve")
                        .header(HttpHeaders.AUTHORIZATION, bearer(lenderUser.accessToken()))
                        .header("Idempotency-Key", approveKey))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.monthlyInterestRate").value(0.10))
                .andExpect(jsonPath("$.totalAmountExpected").value(140000.00))
                .andExpect(jsonPath("$.disbursedAt").isNotEmpty());

        // 5. Idempotent replay with same Idempotency-Key succeeds without duplicating installments or ledger
        mockMvc.perform(post("/api/v1/loans/" + loanId + "/approve")
                        .header(HttpHeaders.AUTHORIZATION, bearer(lenderUser.accessToken()))
                        .header("Idempotency-Key", approveKey))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        // 6. Verify 4 installments and 2 immutable ledger entries reconciled at 140,000.00
        mockMvc.perform(get("/api/v1/loans/" + loanId + "/installments")
                        .header(HttpHeaders.AUTHORIZATION, bearer(borrower.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[0].principalDue").value(25000.00))
                .andExpect(jsonPath("$[0].interestDue").value(10000.00));

        MvcResult ledgerRes = mockMvc.perform(get("/api/v1/loans/" + loanId + "/ledger")
                        .header(HttpHeaders.AUTHORIZATION, bearer(borrower.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].entryType").value("DISBURSEMENT"))
                .andExpect(jsonPath("$[0].amount").value(100000.00))
                .andExpect(jsonPath("$[0].balanceAfter").value(100000.00))
                .andExpect(jsonPath("$[1].entryType").value("INTEREST_SCHEDULED"))
                .andExpect(jsonPath("$[1].amount").value(40000.00))
                .andExpect(jsonPath("$[1].balanceAfter").value(140000.00))
                .andReturn();
        assertThat(objectMapper.readTree(ledgerRes.getResponse().getContentAsString()).size()).isEqualTo(2);

        // 7. Credit limit enforcement: 100k active + 30k new > 120k limit -> 422 CREDIT_LIMIT_EXCEEDED
        mockMvc.perform(post("/api/v1/loans/requests")
                        .header(HttpHeaders.AUTHORIZATION, bearer(borrower.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "lenderId": "%s",
                                  "principalAmount": 30000.00,
                                  "frequency": "MONTHLY",
                                  "installmentCount": 2,
                                  "firstDueDate": "%s"
                                }
                                """.formatted(lenderId, firstDueDate)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("CREDIT_LIMIT_EXCEEDED"));

        // 8. Outsider cannot view loan or ledger (403)
        mockMvc.perform(get("/api/v1/loans/" + loanId + "/ledger")
                        .header(HttpHeaders.AUTHORIZATION, bearer(outsider.accessToken())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("LOAN_ACCESS_DENIED"));

        // 9. Direct lender disbursement within remaining credit limit (20k -> 120k total exposure)
        mockMvc.perform(post("/api/v1/loans")
                        .header(HttpHeaders.AUTHORIZATION, bearer(lenderUser.accessToken()))
                        .header("Idempotency-Key", "direct-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "borrowerUserId": "%s",
                                  "principalAmount": 20000.00,
                                  "interestType": "FRENCH_AMORTIZATION",
                                  "monthlyInterestRate": 0.08,
                                  "frequency": "MONTHLY",
                                  "installmentCount": 2,
                                  "firstDueDate": "%s"
                                }
                                """.formatted(borrower.userId(), firstDueDate)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.interestType").value("FRENCH_AMORTIZATION"));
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
                json.get("user").get("id").asText(),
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

    private record RegisteredUser(String userId, String email, String accessToken) {
    }
}
