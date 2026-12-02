package com.presty.lender;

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
class LenderBridgeFlowIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void executesHybridBridgeAndPrivatePortfolioLifecycleEndToEnd() throws Exception {
        String adminToken = loginAndGetAccessToken("admin@presty.test", "TestAdmin1234!");

        // 1. User applies to become a public Bridge lender -> starts PENDING_APPROVAL & inactive
        RegisteredUser publicLenderUser = registerUser("bridge-lender-" + UUID.randomUUID() + "@presty.test", "Bridge Capital");
        MvcResult applyResult = mockMvc.perform(post("/api/v1/lenders/apply")
                        .header(HttpHeaders.AUTHORIZATION, bearer(publicLenderUser.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "displayName": "Bridge Capital AR",
                                  "description": "Prestamos transparentes en ARS"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.approvalStatus").value("PENDING_APPROVAL"))
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.acceptsPublicRequests").value(false))
                .andReturn();

        String publicLenderId = objectMapper.readTree(applyResult.getResponse().getContentAsString()).get("id").asText();

        // Pending lender cannot access lender management endpoints yet (403)
        mockMvc.perform(get("/api/v1/lender/settings")
                        .header(HttpHeaders.AUTHORIZATION, bearer(publicLenderUser.accessToken())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("LENDER_NOT_APPROVED"));

        // ADMIN sees pending application and approves it
        mockMvc.perform(get("/api/v1/admin/lenders/pending")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == '" + publicLenderId + "')]").isNotEmpty());

        MvcResult approveResult = mockMvc.perform(post("/api/v1/admin/lenders/" + publicLenderId + "/approve")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvalStatus").value("APPROVED"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.inviteCode").isNotEmpty())
                .andReturn();

        assertThat(objectMapper.readTree(approveResult.getResponse().getContentAsString()).get("inviteCode").asText())
                .startsWith("PRESTY-");

        // 2. Approved lender configures settings (normalized frequencies) and opts into public Bridge directory
        mockMvc.perform(put("/api/v1/lender/settings")
                        .header(HttpHeaders.AUTHORIZATION, bearer(publicLenderUser.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "defaultInterestType": "FRENCH_AMORTIZATION",
                                  "defaultMonthlyInterestRate": 0.085,
                                  "allowedFrequencies": ["WEEKLY", "MONTHLY"],
                                  "minAmount": 20000.00,
                                  "maxAmount": 300000.00,
                                  "minInstallments": 2,
                                  "maxInstallments": 12,
                                  "defaultGraceDays": 3,
                                  "defaultDailyLateFeeRate": 0.005,
                                  "minCreditScore": 500,
                                  "acceptsPublicRequests": true,
                                  "description": "Cuotas fijas claras en Cordoba"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.acceptsPublicRequests").value(true))
                .andExpect(jsonPath("$.minCreditScore").value(500))
                .andExpect(jsonPath("$.allowedFrequencies.length()").value(2));

        // 3. Create a private lender (opt-out of Bridge directory) directly via ADMIN
        RegisteredUser privateLenderUser = registerUser("private-lender-" + UUID.randomUUID() + "@presty.test", "Private Lender");
        MvcResult privateLenderResult = mockMvc.perform(post("/api/v1/admin/lenders")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userId": "%s",
                                  "displayName": "Private Portfolio",
                                  "description": "Solo por codigo de invitacion",
                                  "acceptsPublicRequests": false
                                }
                                """.formatted(privateLenderUser.userId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.approvalStatus").value("APPROVED"))
                .andReturn();

        JsonNode privateLenderJson = objectMapper.readTree(privateLenderResult.getResponse().getContentAsString());
        String privateLenderId = privateLenderJson.get("id").asText();
        String privateInviteCode = privateLenderJson.get("inviteCode").asText();

        // 4. Borrower browses Bridge directory -> sees public lender, NOT private lender
        RegisteredUser borrower = registerUser("borrower-" + UUID.randomUUID() + "@presty.test", "Sofia Diaz");

        mockMvc.perform(get("/api/v1/lenders/directory")
                        .param("frequency", "MONTHLY")
                        .header(HttpHeaders.AUTHORIZATION, bearer(borrower.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.lenderId == '" + publicLenderId + "')]").isNotEmpty())
                .andExpect(jsonPath("$[?(@.lenderId == '" + privateLenderId + "')]").isEmpty());

        // Borrower without completed documentary profile cannot request Bridge verification (422)
        mockMvc.perform(post("/api/v1/lenders/" + publicLenderId + "/verification-requests")
                        .header(HttpHeaders.AUTHORIZATION, bearer(borrower.accessToken())))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("IDENTITY_PROFILE_INCOMPLETE"));

        // Complete borrower documentary profile once
        String borrowerDni = "35" + Math.abs(UUID.randomUUID().hashCode() % 1_000_000);
        mockMvc.perform(put("/api/v1/profile/identity")
                        .header(HttpHeaders.AUTHORIZATION, bearer(borrower.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "Sofia Diaz",
                                  "documentType": "DNI",
                                  "documentNumber": "%s",
                                  "phone": "+5493515550011",
                                  "address": "Av. Velez Sarsfield 800, Cordoba",
                                  "documentFileKey": "kyc/sofia-dni.jpg"
                                }
                                """.formatted(borrowerDni)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profileCompleted").value(true));

        // 5. Borrower submits Bridge verification to public lender -> PENDING_VERIFICATION
        mockMvc.perform(post("/api/v1/lenders/" + publicLenderId + "/verification-requests")
                        .header(HttpHeaders.AUTHORIZATION, bearer(borrower.accessToken())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_VERIFICATION"))
                .andExpect(jsonPath("$.origin").value("BRIDGE"));

        // Public lender lists pending borrowers and sees scoped identity profile
        mockMvc.perform(get("/api/v1/lender/borrowers")
                        .param("status", "PENDING_VERIFICATION")
                        .header(HttpHeaders.AUTHORIZATION, bearer(publicLenderUser.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].borrowerUserId").value(borrower.userId()))
                .andExpect(jsonPath("$[0].borrowerProfile.documentNumber").value(borrowerDni));

        // Public lender rejects -> REJECTED + cooldown active + profile hidden
        mockMvc.perform(post("/api/v1/lender/borrowers/" + borrower.userId() + "/reject")
                        .header(HttpHeaders.AUTHORIZATION, bearer(publicLenderUser.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"reason": "Comprobante ilegible"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.cooldownUntil").isNotEmpty())
                .andExpect(jsonPath("$.borrowerProfile").isEmpty());

        // Immediate Bridge retry is blocked by cooldown (422)
        mockMvc.perform(post("/api/v1/lenders/" + publicLenderId + "/verification-requests")
                        .header(HttpHeaders.AUTHORIZATION, bearer(borrower.accessToken())))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("VERIFICATION_COOLDOWN_ACTIVE"))
                .andExpect(jsonPath("$.cooldownUntil").isNotEmpty());

        // Direct linking by the lender bypasses cooldown and activates immediately with credit limit
        mockMvc.perform(post("/api/v1/lender/borrowers")
                        .header(HttpHeaders.AUTHORIZATION, bearer(publicLenderUser.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "documentNumber": "%s",
                                  "activateImmediately": true,
                                  "creditLimit": 150000.00,
                                  "privateNotes": "Verificada personalmente"
                                }
                                """.formatted(borrowerDni)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.creditLimit").value(150000.00))
                .andExpect(jsonPath("$.borrowerProfile.documentNumber").value(borrowerDni));

        // Lender blocks and unblocks borrower locally via PATCH
        mockMvc.perform(patch("/api/v1/lender/borrowers/" + borrower.userId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(publicLenderUser.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"blocked": true, "blockedReason": "Atraso reiterado"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BLOCKED"));

        mockMvc.perform(patch("/api/v1/lender/borrowers/" + borrower.userId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(publicLenderUser.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"blocked": false, "creditLimit": 180000.00}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.creditLimit").value(180000.00));

        // 6. Private lender rejects public Bridge requests (422) but accepts join-by-code -> verify
        mockMvc.perform(post("/api/v1/lenders/" + privateLenderId + "/verification-requests")
                        .header(HttpHeaders.AUTHORIZATION, bearer(borrower.accessToken())))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("LENDER_NOT_ACCEPTING_PUBLIC_REQUESTS"));

        mockMvc.perform(post("/api/v1/lenders/join-by-code")
                        .header(HttpHeaders.AUTHORIZATION, bearer(borrower.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"inviteCode": "%s"}
                                """.formatted(privateInviteCode.toLowerCase())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_VERIFICATION"))
                .andExpect(jsonPath("$.origin").value("INVITE_LINK"));

        mockMvc.perform(post("/api/v1/lender/borrowers/" + borrower.userId() + "/verify")
                        .header(HttpHeaders.AUTHORIZATION, bearer(privateLenderUser.accessToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"creditLimit": 90000.00, "privateNotes": "Referida por cliente"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.creditLimit").value(90000.00));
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

    private record RegisteredUser(String userId, String accessToken) {
    }
}
