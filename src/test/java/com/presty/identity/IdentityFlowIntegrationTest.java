package com.presty.identity;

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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@ActiveProfiles("test")
class IdentityFlowIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void supportsRegistrationLoginRefreshDocumentaryProfileAndImmediateAdminBanRevocation() throws Exception {
        // 1. Bootstrap ADMIN can log in immediately
        String adminAccessToken = loginAndGetAccessToken("admin@presty.test", "TestAdmin1234!");

        // 2. Borrower registers and receives JWT tokens
        String borrowerEmail = "borrower-" + UUID.randomUUID() + "@presty.test";
        MvcResult registerResult = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "%s",
                                  "password": "Password123!",
                                  "fullName": "Juan Perez"
                                }
                                """.formatted(borrowerEmail)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty())
                .andExpect(jsonPath("$.user.role").value("BORROWER"))
                .andExpect(jsonPath("$.user.status").value("ACTIVE"))
                .andExpect(jsonPath("$.user.profileCompleted").value(false))
                .andReturn();

        JsonNode registerJson = objectMapper.readTree(registerResult.getResponse().getContentAsString());
        String borrowerId = registerJson.get("user").get("id").asText();
        String borrowerAccessToken = registerJson.get("accessToken").asText();
        String borrowerRefreshToken = registerJson.get("refreshToken").asText();

        // Duplicate email registration fails with 409 Conflict
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "%s",
                                  "password": "Password123!",
                                  "fullName": "Otro Usuario"
                                }
                                """.formatted(borrowerEmail.toUpperCase())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("EMAIL_ALREADY_REGISTERED"));

        // Refresh token cannot be used as Bearer access token
        mockMvc.perform(get("/api/v1/profile/identity")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + borrowerRefreshToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("AUTHENTICATION_REQUIRED"));

        // Refresh endpoint issues new valid tokens
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"refreshToken": "%s"}
                                """.formatted(borrowerRefreshToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());

        // 3. Borrower completes reusable documentary profile
        String uniqueDni = "38" + Math.abs(UUID.randomUUID().hashCode() % 1_000_000);
        MvcResult profileResult = mockMvc.perform(put("/api/v1/profile/identity")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + borrowerAccessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "Juan Carlos Perez",
                                  "documentType": "DNI",
                                  "documentNumber": "%s",
                                  "phone": "+5493515551234",
                                  "address": "Av. Colon 1234, Cordoba",
                                  "documentFileKey": "kyc/juan-dni-front.jpg"
                                }
                                """.formatted(uniqueDni)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profileCompleted").value(true))
                .andExpect(jsonPath("$.profileCompletedAt").isNotEmpty())
                .andExpect(jsonPath("$.documentNumber").value(uniqueDni))
                .andReturn();

        String firstCompletedAt = objectMapper.readTree(profileResult.getResponse().getContentAsString())
                .get("profileCompletedAt").asText();
        assertThat(firstCompletedAt).isNotBlank();

        // Second borrower cannot claim the same global documentNumber (409)
        String secondEmail = "second-" + UUID.randomUUID() + "@presty.test";
        MvcResult secondReg = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "%s",
                                  "password": "Password123!",
                                  "fullName": "Maria Gomez"
                                }
                                """.formatted(secondEmail)))
                .andExpect(status().isCreated())
                .andReturn();
        String secondToken = objectMapper.readTree(secondReg.getResponse().getContentAsString())
                .get("accessToken").asText();

        mockMvc.perform(put("/api/v1/profile/identity")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + secondToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "Maria Gomez",
                                  "documentType": "DNI",
                                  "documentNumber": "%s",
                                  "phone": "+5493515559999",
                                  "address": "Bv. San Juan 500, Cordoba",
                                  "documentFileKey": "kyc/maria-dni.jpg"
                                }
                                """.formatted(uniqueDni)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("DOCUMENT_NUMBER_ALREADY_REGISTERED"));

        // 4. Borrower cannot access ADMIN moderation endpoints (403)
        mockMvc.perform(post("/api/v1/admin/users/" + borrowerId + "/ban")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + borrowerAccessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"reason": "Unauthorized attempt"}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));

        // 5. ADMIN bans borrower -> existing access token is revoked immediately, login/refresh blocked
        mockMvc.perform(post("/api/v1/admin/users/" + borrowerId + "/ban")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminAccessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"reason": "Fraudulent documentation"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BANNED"));

        mockMvc.perform(get("/api/v1/profile/identity")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + borrowerAccessToken))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "%s", "password": "Password123!"}
                                """.formatted(borrowerEmail)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCOUNT_NOT_ACTIVE"));

        // 6. ADMIN unbans borrower -> account returns to ACTIVE and token works again
        mockMvc.perform(post("/api/v1/admin/users/" + borrowerId + "/unban")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminAccessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        mockMvc.perform(get("/api/v1/profile/identity")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + borrowerAccessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(borrowerEmail));
    }

    @Test
    void corsPreflightAllowsConfiguredOriginAndRejectsUnknownOrigin() throws Exception {
        mockMvc.perform(options("/api/v1/loans")
                        .header(HttpHeaders.ORIGIN, "http://localhost:5173")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "Authorization, Content-Type, Idempotency-Key"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:5173"))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS, "true"));

        mockMvc.perform(options("/api/v1/loans")
                        .header(HttpHeaders.ORIGIN, "https://untrusted.example")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }

    private String loginAndGetAccessToken(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "%s", "password": "%s"}
                                """.formatted(email, password)))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("accessToken").asText();
    }
}
