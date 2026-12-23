package br.eriktails.abccar.relay;

/**
 * Bounded exponential backoff used only while an on-demand relay session is
 * active. Once the attempts are exhausted the caller must stop retrying.
 */
public final class RelayRetryPolicy {

    public static final int DEFAULT_MAX_ATTEMPTS = 5;
    public static final long DEFAULT_BASE_DELAY_MS = 2000L;
    public static final long DEFAULT_MAX_DELAY_MS = 30000L;

    private final int maxAttempts;
    private final long baseDelayMs;
    private final long maxDelayMs;

    public RelayRetryPolicy() {
        this(DEFAULT_MAX_ATTEMPTS, DEFAULT_BASE_DELAY_MS, DEFAULT_MAX_DELAY_MS);
    }

    public RelayRetryPolicy(int maxAttempts, long baseDelayMs, long maxDelayMs) {
        if (maxAttempts < 1) throw new IllegalArgumentException("maxAttempts < 1");
        if (baseDelayMs < 1L) throw new IllegalArgumentException("baseDelayMs < 1");
        if (maxDelayMs < baseDelayMs) throw new IllegalArgumentException("maxDelayMs < baseDelayMs");
        this.maxAttempts = maxAttempts;
        this.baseDelayMs = baseDelayMs;
        this.maxDelayMs = maxDelayMs;
    }

    public int maxAttempts() {
        return maxAttempts;
    }

    /**
     * Returns the delay for a 0-based retry attempt, or -1 when no more retries
     * are allowed. Attempts produce base, 2x base, 4x ... capped at maxDelay.
     */
    public long delayForAttempt(int attempt) {
        if (attempt < 0 || attempt >= maxAttempts) return -1L;
        long delay = baseDelayMs;
        for (int i = 0; i < attempt; i++) {
            if (delay >= maxDelayMs) return maxDelayMs;
            if (delay > maxDelayMs / 2L) return maxDelayMs;
            delay *= 2L;
        }
        return Math.min(delay, maxDelayMs);
    }
}
