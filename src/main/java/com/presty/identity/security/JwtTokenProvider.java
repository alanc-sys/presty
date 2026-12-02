package com.presty.identity.security;

import com.presty.identity.UserRole;
import com.presty.shared.config.PrestyProperties;
import com.presty.shared.time.BusinessClock;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;
import java.util.UUID;

/**
 * Issues and validates HS256 JWT access and refresh tokens with strict token_type separation.
 */
@Component
public class JwtTokenProvider {

    private static final String CLAIM_EMAIL = "email";
    private static final String CLAIM_ROLE = "role";
    private static final String CLAIM_TOKEN_TYPE = "token_type";
    private static final String TYPE_ACCESS = "ACCESS";
    private static final String TYPE_REFRESH = "REFRESH";
    private static final int MIN_SECRET_BYTES = 32;

    private final SecretKey signingKey;
    private final Duration accessTokenTtl;
    private final Duration refreshTokenTtl;
    private final BusinessClock clock;

    public JwtTokenProvider(PrestyProperties properties, BusinessClock clock) {
        String secret = properties.security().jwt().secret();
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
            throw new IllegalStateException(
                    "presty.security.jwt.secret must be configured with at least " + MIN_SECRET_BYTES + " bytes"
            );
        }
        this.signingKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.accessTokenTtl = Duration.ofMinutes(properties.security().jwt().accessTokenExpirationMinutes());
        this.refreshTokenTtl = Duration.ofDays(properties.security().jwt().refreshTokenExpirationDays());
        this.clock = clock;
    }

    public String generateAccessToken(UUID userId, String email, UserRole role) {
        return buildToken(userId, email, role, TYPE_ACCESS, accessTokenTtl);
    }

    public String generateRefreshToken(UUID userId, String email, UserRole role) {
        return buildToken(userId, email, role, TYPE_REFRESH, refreshTokenTtl);
    }

    public long accessTokenExpirationSeconds() {
        return accessTokenTtl.toSeconds();
    }

    public Optional<ParsedToken> parseAccessToken(String token) {
        return parseToken(token, TYPE_ACCESS);
    }

    public Optional<ParsedToken> parseRefreshToken(String token) {
        return parseToken(token, TYPE_REFRESH);
    }

    private String buildToken(UUID userId, String email, UserRole role, String tokenType, Duration ttl) {
        Instant now = clock.now();
        Instant expiry = now.plus(ttl);
        return Jwts.builder()
                .subject(userId.toString())
                .claim(CLAIM_EMAIL, email)
                .claim(CLAIM_ROLE, role.name())
                .claim(CLAIM_TOKEN_TYPE, tokenType)
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .signWith(signingKey)
                .compact();
    }

    private Optional<ParsedToken> parseToken(String token, String expectedType) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(signingKey)
                    .clock(() -> Date.from(clock.now()))
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();

            String tokenType = claims.get(CLAIM_TOKEN_TYPE, String.class);
            if (!expectedType.equals(tokenType)) {
                return Optional.empty();
            }

            UUID userId = UUID.fromString(claims.getSubject());
            String email = claims.get(CLAIM_EMAIL, String.class);
            UserRole role = UserRole.valueOf(claims.get(CLAIM_ROLE, String.class));
            return Optional.of(new ParsedToken(userId, email, role));
        } catch (JwtException | IllegalArgumentException ex) {
            return Optional.empty();
        }
    }

    public record ParsedToken(UUID userId, String email, UserRole role) {
    }
}
