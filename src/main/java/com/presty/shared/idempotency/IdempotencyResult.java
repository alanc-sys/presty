package com.presty.shared.idempotency;

public record IdempotencyResult<T>(
        int status,
        T body,
        boolean replayed
) {

    public static <T> IdempotencyResult<T> executed(int status, T body) {
        return new IdempotencyResult<>(status, body, false);
    }

    public static <T> IdempotencyResult<T> replayed(int status, T body) {
        return new IdempotencyResult<>(status, body, true);
    }
}
