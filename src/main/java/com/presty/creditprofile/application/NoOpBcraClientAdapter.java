package com.presty.creditprofile.application;

import org.springframework.stereotype.Component;

/**
 * Safe default BCRA adapter used when no live HTTP integration is active.
 * Always degrades gracefully to UNAVAILABLE without failing credit profile retrieval.
 */
@Component
public class NoOpBcraClientAdapter implements BcraClientPort {

    @Override
    public BcraFetchResult fetchByCuitCuil(String cuitCuil) {
        return BcraFetchResult.unavailable("BCRA live client is not configured in this environment");
    }
}
