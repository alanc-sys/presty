package com.presty.identity.application;

import com.presty.identity.UserRole;
import com.presty.identity.UserStatus;
import com.presty.identity.UserSummary;
import com.presty.identity.domain.User;
import com.presty.identity.persistence.UserRepository;
import com.presty.identity.security.JwtTokenProvider;
import com.presty.shared.error.ConflictException;
import com.presty.shared.error.ForbiddenOperationException;
import com.presty.shared.error.UnauthorizedException;
import com.presty.shared.time.BusinessClock;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.UUID;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;
    private final BusinessClock clock;

    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtTokenProvider jwtTokenProvider,
            BusinessClock clock
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenProvider = jwtTokenProvider;
        this.clock = clock;
    }

    @Transactional
    public AuthTokens register(String email, String rawPassword, String fullName) {
        String normalizedEmail = normalizeEmail(email);
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ConflictException("EMAIL_ALREADY_REGISTERED", "An account with this email already exists");
        }

        User user = new User(
                UUID.randomUUID(),
                normalizedEmail,
                passwordEncoder.encode(rawPassword),
                UserRole.BORROWER,
                UserStatus.ACTIVE,
                fullName.trim(),
                clock.now()
        );
        userRepository.save(user);

        return issueTokens(user);
    }

    @Transactional(readOnly = true)
    public AuthTokens login(String email, String rawPassword) {
        String normalizedEmail = normalizeEmail(email);
        User user = userRepository.findByEmailIgnoreCase(normalizedEmail)
                .orElseThrow(() -> new UnauthorizedException("INVALID_CREDENTIALS", "Invalid email or password"));

        if (user.getPasswordHash() == null || !passwordEncoder.matches(rawPassword, user.getPasswordHash())) {
            throw new UnauthorizedException("INVALID_CREDENTIALS", "Invalid email or password");
        }

        ensureGloballyActive(user);
        return issueTokens(user);
    }

    @Transactional(readOnly = true)
    public AuthTokens refresh(String refreshToken) {
        JwtTokenProvider.ParsedToken parsed = jwtTokenProvider.parseRefreshToken(refreshToken)
                .orElseThrow(() -> new UnauthorizedException("INVALID_REFRESH_TOKEN", "Refresh token is invalid or expired"));

        User user = userRepository.findById(parsed.userId())
                .orElseThrow(() -> new UnauthorizedException("INVALID_REFRESH_TOKEN", "Account no longer exists"));

        ensureGloballyActive(user);
        return issueTokens(user);
    }

    private void ensureGloballyActive(User user) {
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new ForbiddenOperationException(
                    "ACCOUNT_NOT_ACTIVE",
                    "Account is currently " + user.getStatus().name()
            );
        }
    }

    private AuthTokens issueTokens(User user) {
        String accessToken = jwtTokenProvider.generateAccessToken(user.getId(), user.getEmail(), user.getRole());
        String refreshToken = jwtTokenProvider.generateRefreshToken(user.getId(), user.getEmail(), user.getRole());
        return new AuthTokens(
                accessToken,
                refreshToken,
                jwtTokenProvider.accessTokenExpirationSeconds(),
                user.toSummary()
        );
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    public record AuthTokens(
            String accessToken,
            String refreshToken,
            long expiresInSeconds,
            UserSummary user
    ) {
    }
}
