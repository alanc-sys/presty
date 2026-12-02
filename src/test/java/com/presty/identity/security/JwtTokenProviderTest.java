package com.presty.identity.security;

import com.presty.identity.UserRole;
import com.presty.shared.config.PrestyProperties;
import com.presty.shared.time.BusinessClock;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtTokenProviderTest {

    private static final String VALID_SECRET = "0123456789abcdef0123456789abcdef-presty-test-secret";

    @Test
    void issuesAndParsesAccessAndRefreshTokensWithStrictTypeSeparation() {
        BusinessClock clock = BusinessClock.fixed(Instant.parse("2026-12-15T12:00:00Z"), BusinessClock.BUENOS_AIRES);
        JwtTokenProvider provider = new JwtTokenProvider(buildProperties(VALID_SECRET, 15, 7), clock);
        UUID userId = UUID.randomUUID();

        String accessToken = provider.generateAccessToken(userId, "borrower@presty.test", UserRole.BORROWER);
        String refreshToken = provider.generateRefreshToken(userId, "borrower@presty.test", UserRole.BORROWER);

        Optional<JwtTokenProvider.ParsedToken> parsedAccess = provider.parseAccessToken(accessToken);
        assertThat(parsedAccess).isPresent();
        assertThat(parsedAccess.get().userId()).isEqualTo(userId);
        assertThat(parsedAccess.get().email()).isEqualTo("borrower@presty.test");
        assertThat(parsedAccess.get().role()).isEqualTo(UserRole.BORROWER);

        // Refresh token must not be accepted as access token, and vice versa
        assertThat(provider.parseAccessToken(refreshToken)).isEmpty();
        assertThat(provider.parseRefreshToken(accessToken)).isEmpty();
        assertThat(provider.parseRefreshToken(refreshToken)).isPresent();
    }

    @Test
    void rejectsExpiredTokensAndForeignSignatures() {
        Instant issuedAt = Instant.parse("2026-12-15T12:00:00Z");
        JwtTokenProvider issuer = new JwtTokenProvider(
                buildProperties(VALID_SECRET, 15, 7),
                BusinessClock.fixed(issuedAt, BusinessClock.BUENOS_AIRES)
        );
        String token = issuer.generateAccessToken(UUID.randomUUID(), "user@presty.test", UserRole.BORROWER);

        JwtTokenProvider afterExpiry = new JwtTokenProvider(
                buildProperties(VALID_SECRET, 15, 7),
                BusinessClock.fixed(issuedAt.plusSeconds(16 * 60), BusinessClock.BUENOS_AIRES)
        );
        assertThat(afterExpiry.parseAccessToken(token)).isEmpty();

        JwtTokenProvider differentSecret = new JwtTokenProvider(
                buildProperties("different-secret-key-with-at-least-32-bytes-length", 15, 7),
                BusinessClock.fixed(issuedAt.plusSeconds(60), BusinessClock.BUENOS_AIRES)
        );
        assertThat(differentSecret.parseAccessToken(token)).isEmpty();
    }

    @Test
    void failsFastWhenJwtSecretIsTooShort() {
        BusinessClock clock = BusinessClock.fixed(Instant.parse("2026-12-15T12:00:00Z"), BusinessClock.BUENOS_AIRES);
        assertThatThrownBy(() -> new JwtTokenProvider(buildProperties("too-short", 15, 7), clock))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("at least 32 bytes");
    }

    private static PrestyProperties buildProperties(String secret, long accessMinutes, long refreshDays) {
        return new PrestyProperties(
                "ARS",
                "America/Argentina/Buenos_Aires",
                new PrestyProperties.LenderProperties(true),
                new PrestyProperties.BridgeProperties(5, 30),
                new PrestyProperties.IntegrationsProperties(
                        new PrestyProperties.BcraProperties(false, 24),
                        new PrestyProperties.OcrProperties(false),
                        new PrestyProperties.NotificationsProperties(false, false)
                ),
                new PrestyProperties.SecurityProperties(
                        new PrestyProperties.JwtProperties(secret, accessMinutes, refreshDays)
                ),
                new PrestyProperties.BootstrapProperties("admin@presty.test", "TestAdmin1234!")
        );
    }
}
