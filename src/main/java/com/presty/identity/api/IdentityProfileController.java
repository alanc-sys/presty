package com.presty.identity.api;

import com.presty.identity.AuthenticatedUser;
import com.presty.identity.DocumentType;
import com.presty.identity.IdentityProfileView;
import com.presty.identity.application.IdentityProfileService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/profile/identity")
@Tag(name = "Identity Profile", description = "Reusable borrower documentary profile")
public class IdentityProfileController {

    private final IdentityProfileService profileService;

    public IdentityProfileController(IdentityProfileService profileService) {
        this.profileService = profileService;
    }

    @GetMapping
    @Operation(summary = "Get the authenticated user's documentary identity profile")
    public ResponseEntity<IdentityProfileView> getOwnProfile(
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        return ResponseEntity.ok(profileService.getIdentityProfile(currentUser.userId()));
    }

    @PutMapping
    @Operation(summary = "Complete or update the authenticated user's reusable documentary profile")
    public ResponseEntity<IdentityProfileView> updateOwnProfile(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody UpdateIdentityProfileRequest request
    ) {
        IdentityProfileView updated = profileService.updateOwnProfile(
                currentUser.userId(),
                request.fullName(),
                request.documentType(),
                request.documentNumber(),
                request.phone(),
                request.address(),
                request.documentFileKey()
        );
        return ResponseEntity.ok(updated);
    }

    public record UpdateIdentityProfileRequest(
            @NotBlank @Size(max = 160) String fullName,
            @NotNull DocumentType documentType,
            @NotBlank @Size(max = 40) String documentNumber,
            @NotBlank @Size(max = 40) String phone,
            @NotBlank @Size(max = 255) String address,
            @NotBlank @Size(max = 255) String documentFileKey
    ) {
    }
}
