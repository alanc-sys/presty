package com.presty.creditprofile;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Separate external BCRA Central de Deudores bureau block.
 * Degrades gracefully (NOT_FOUND / UNAVAILABLE) without altering Presty's internal score.
 */
public record BcraReportView(
        UUID id,
        String cuitCuil,
        Integer worstSituation,
        BigDecimal totalDebtThousands,
        int bouncedChecksCount,
        int entitiesCount,
        BcraFetchStatus fetchStatus,
        String errorMessage,
        boolean cached,
        Instant fetchedAt,
        Instant expiresAt
) {
}
