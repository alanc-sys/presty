package com.presty.identity.application;

import com.presty.identity.UserSummary;
import com.presty.identity.domain.User;
import com.presty.identity.persistence.UserRepository;
import com.presty.shared.error.BusinessRuleException;
import com.presty.shared.error.ResourceNotFoundException;
import com.presty.shared.time.BusinessClock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class AdminUserModerationService {

    private final UserRepository userRepository;
    private final BusinessClock clock;

    public AdminUserModerationService(UserRepository userRepository, BusinessClock clock) {
        this.userRepository = userRepository;
        this.clock = clock;
    }

    @Transactional
    public UserSummary suspendUser(UUID targetUserId, UUID adminUserId, String reason) {
        guardSelfModeration(targetUserId, adminUserId);
        User user = getUserOrThrow(targetUserId);
        user.suspend(reason.trim(), adminUserId, clock.now());
        userRepository.save(user);
        return user.toSummary();
    }

    @Transactional
    public UserSummary banUser(UUID targetUserId, UUID adminUserId, String reason) {
        guardSelfModeration(targetUserId, adminUserId);
        User user = getUserOrThrow(targetUserId);
        user.ban(reason.trim(), adminUserId, clock.now());
        userRepository.save(user);
        return user.toSummary();
    }

    @Transactional
    public UserSummary unbanUser(UUID targetUserId) {
        User user = getUserOrThrow(targetUserId);
        user.unban(clock.now());
        userRepository.save(user);
        return user.toSummary();
    }

    private void guardSelfModeration(UUID targetUserId, UUID adminUserId) {
        if (targetUserId.equals(adminUserId)) {
            throw new BusinessRuleException(
                    "SELF_MODERATION_NOT_ALLOWED",
                    "Administrators cannot suspend or ban their own account"
            );
        }
    }

    private User getUserOrThrow(UUID userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("USER_NOT_FOUND", "User not found: " + userId));
    }
}
