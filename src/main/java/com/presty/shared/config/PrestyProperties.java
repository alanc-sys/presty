package com.presty.shared.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;
import org.springframework.validation.annotation.Validated;

import java.util.List;

@Validated
@ConfigurationProperties(prefix = "presty")
public record PrestyProperties(
        @NotBlank String currency,
        @NotBlank String timezone,
        @NotNull @Valid LenderProperties lender,
        @NotNull @Valid BridgeProperties bridge,
        @NotNull @Valid IntegrationsProperties integrations,
        @NotNull @Valid SecurityProperties security,
        @NotNull @Valid BootstrapProperties bootstrap
) {

    public record LenderProperties(
            boolean publicRegistrationEnabled
    ) {
    }

    public record BridgeProperties(
            @Positive int maxPendingVerificationsPerBorrower,
            @Positive int rejectionCooldownDays
    ) {
    }

    public record IntegrationsProperties(
            @NotNull @Valid BcraProperties bcra,
            @NotNull @Valid OcrProperties ocr,
            @NotNull @Valid NotificationsProperties notifications
    ) {
    }

    public record BcraProperties(
            boolean enabled,
            @Positive int cacheTtlHours
    ) {
    }

    public record OcrProperties(
            boolean enabled
    ) {
    }

    public record NotificationsProperties(
            boolean whatsappEnabled,
            boolean emailEnabled
    ) {
    }

    public record SecurityProperties(
            @NotNull @Valid JwtProperties jwt,
            CorsProperties cors
    ) {
        @ConstructorBinding
        public SecurityProperties {
            if (cors == null) {
                cors = new CorsProperties(List.of("http://localhost:5173", "http://localhost:3000"));
            }
        }

        public SecurityProperties(JwtProperties jwt) {
            this(jwt, new CorsProperties(List.of("http://localhost:5173", "http://localhost:3000")));
        }
    }

    public record CorsProperties(
            List<String> allowedOrigins
    ) {
        public CorsProperties {
            allowedOrigins = allowedOrigins == null ? List.of() : List.copyOf(allowedOrigins);
        }
    }

    public record JwtProperties(
            String secret,
            @Positive long accessTokenExpirationMinutes,
            @Positive long refreshTokenExpirationDays
    ) {
    }

    public record BootstrapProperties(
            String adminEmail,
            String adminPassword
    ) {
    }
}
