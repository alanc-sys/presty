package com.presty.identity.application;

import com.presty.identity.DocumentType;
import com.presty.identity.IdentityFacade;
import com.presty.identity.IdentityProfileView;
import com.presty.identity.UserSummary;
import com.presty.identity.domain.User;
import com.presty.identity.persistence.UserRepository;
import com.presty.shared.error.ConflictException;
import com.presty.shared.error.ResourceNotFoundException;
import com.presty.shared.time.BusinessClock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
public class IdentityProfileService implements IdentityFacade {

    private final UserRepository userRepository;
    private final BusinessClock clock;

    public IdentityProfileService(UserRepository userRepository, BusinessClock clock) {
        this.userRepository = userRepository;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UserSummary> findSummaryById(UUID userId) {
        return userRepository.findById(userId).map(User::toSummary);
    }

    @Override
    @Transactional(readOnly = true)
    public UserSummary getSummaryById(UUID userId) {
        return getUserOrThrow(userId).toSummary();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UserSummary> findSummaryByEmail(String email) {
        if (email == null || email.isBlank()) {
            return Optional.empty();
        }
        return userRepository.findByEmailIgnoreCase(email.trim().toLowerCase(Locale.ROOT)).map(User::toSummary);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UserSummary> findSummaryByDocumentNumber(String documentNumber) {
        if (documentNumber == null || documentNumber.isBlank()) {
            return Optional.empty();
        }
        return userRepository.findByDocumentNumber(normalizeDocumentNumber(documentNumber)).map(User::toSummary);
    }

    @Override
    @Transactional(readOnly = true)
    public IdentityProfileView getIdentityProfile(UUID userId) {
        return getUserOrThrow(userId).toProfileView();
    }

    @Transactional
    public IdentityProfileView updateOwnProfile(
            UUID userId,
            String fullName,
            DocumentType documentType,
            String documentNumber,
            String phone,
            String address,
            String documentFileKey
    ) {
        User user = getUserOrThrow(userId);
        String normalizedDoc = normalizeDocumentNumber(documentNumber);

        if (userRepository.existsByDocumentNumberAndIdNot(normalizedDoc, userId)) {
            throw new ConflictException(
                    "DOCUMENT_NUMBER_ALREADY_REGISTERED",
                    "Document number is already associated with another user"
            );
        }

        user.updateIdentityProfile(
                fullName.trim(),
                documentType,
                normalizedDoc,
                phone.trim(),
                address.trim(),
                documentFileKey.trim(),
                clock.now()
        );
        userRepository.save(user);
        return user.toProfileView();
    }

    @Override
    @Transactional
    public void promoteToLender(UUID userId) {
        User user = getUserOrThrow(userId);
        user.promoteToLender(clock.now());
        userRepository.save(user);
    }

    private User getUserOrThrow(UUID userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("USER_NOT_FOUND", "User not found: " + userId));
    }

    private static String normalizeDocumentNumber(String raw) {
        return raw.trim().replaceAll("\\s+", "");
    }
}
