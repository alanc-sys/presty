package com.presty.creditprofile.application;

import com.presty.creditprofile.BcraFetchStatus;

import java.math.BigDecimal;

/**
 * Result returned by a {@link BcraClientPort} implementation.
 */
public record BcraFetchResult(
        BcraFetchStatus status,
        Integer worstSituation,
        BigDecimal totalDebtThousands,
        int bouncedChecksCount,
        int entitiesCount,
        String rawPayloadJson,
        String errorMessage
) {

    public static BcraFetchResult unavailable(String message) {
        return new BcraFetchResult(BcraFetchStatus.UNAVAILABLE, null, null, 0, 0, null, message);
    }

    public static BcraFetchResult notFound(String message) {
        return new BcraFetchResult(BcraFetchStatus.NOT_FOUND, null, null, 0, 0, null, message);
    }
}
