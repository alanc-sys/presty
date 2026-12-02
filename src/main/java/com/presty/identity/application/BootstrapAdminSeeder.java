package com.presty.identity.application;

import com.presty.identity.UserRole;
import com.presty.identity.UserStatus;
import com.presty.identity.domain.User;
import com.presty.identity.persistence.UserRepository;
import com.presty.shared.config.PrestyProperties;
import com.presty.shared.time.BusinessClock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.UUID;

/**
 * Idempotently creates the initial ADMIN account from presty.bootstrap.* configuration on startup.
 */
@Component
public class BootstrapAdminSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(BootstrapAdminSeeder.class);

    private final PrestyProperties properties;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final BusinessClock clock;

    public BootstrapAdminSeeder(
            PrestyProperties properties,
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            BusinessClock clock
    ) {
        this.properties = properties;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        String email = properties.bootstrap().adminEmail();
        String password = properties.bootstrap().adminPassword();
        if (email == null || email.isBlank() || password == null || password.isBlank()) {
            return;
        }

        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            return;
        }

        User admin = new User(
                UUID.randomUUID(),
                normalizedEmail,
                passwordEncoder.encode(password),
                UserRole.ADMIN,
                UserStatus.ACTIVE,
                "Presty Admin",
                clock.now()
        );
        userRepository.save(admin);
        log.info("Bootstrapped initial ADMIN account: {}", normalizedEmail);
    }
}
