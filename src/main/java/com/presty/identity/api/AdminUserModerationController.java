package com.presty.identity.api;

import com.presty.identity.AuthenticatedUser;
import com.presty.identity.UserSummary;
import com.presty.identity.application.AdminUserModerationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/users")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin User Moderation", description = "Platform-level account suspension and global bans")
public class AdminUserModerationController {

    private final AdminUserModerationService moderationService;

    public AdminUserModerationController(AdminUserModerationService moderationService) {
        this.moderationService = moderationService;
    }

    @PostMapping("/{id}/suspend")
    @Operation(summary = "Globally suspend a user account")
    public ResponseEntity<UserSummary> suspend(
            @PathVariable UUID id,
            @AuthenticationPrincipal AuthenticatedUser admin,
            @Valid @RequestBody ModerationReasonRequest request
    ) {
        return ResponseEntity.ok(moderationService.suspendUser(id, admin.userId(), request.reason()));
    }

    @PostMapping("/{id}/ban")
    @Operation(summary = "Globally ban a user account")
    public ResponseEntity<UserSummary> ban(
            @PathVariable UUID id,
            @AuthenticationPrincipal AuthenticatedUser admin,
            @Valid @RequestBody ModerationReasonRequest request
    ) {
        return ResponseEntity.ok(moderationService.banUser(id, admin.userId(), request.reason()));
    }

    @PostMapping("/{id}/unban")
    @Operation(summary = "Restore a suspended or banned user account back to ACTIVE")
    public ResponseEntity<UserSummary> unban(@PathVariable UUID id) {
        return ResponseEntity.ok(moderationService.unbanUser(id));
    }

    public record ModerationReasonRequest(
            @NotBlank @Size(max = 500) String reason
    ) {
    }
}
