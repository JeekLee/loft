package com.jeeklee.loft.shared.setting.storage.config;

import com.jeeklee.loft.shared.setting.storage.oci.BoundedInstancePrincipalBuilder;
import com.oracle.bmc.ClientConfiguration;
import com.oracle.bmc.retrier.RetryConfiguration;
import com.oracle.bmc.waiter.FixedTimeDelayStrategy;
import com.oracle.bmc.waiter.TerminationStrategy;
import com.oracle.bmc.waiter.WaiterConfiguration;
import java.time.Duration;

/**
 * Timeouts and retries of the OCI clients (review P3 I1, Ruling R34). The SDK default (8 attempts, up to 600 s, 60 s
 * read timeout) would keep an upload or a media URL request open past Cloudflare's ~100 s origin timeout during an OCI
 * outage: the browser would get a 524 instead of {@code UPL-008}, retry, and a late success could double the upload.
 * These HTTP budgets end every call in about 10 s (API calls) or 35 s (a put). IMDS and federation have their own
 * 5 s ceilings and 500 ms/1 s HTTP timeouts in {@link BoundedInstancePrincipalBuilder}.
 */
public final class OciClientSettings {

    static final int API_CONNECT_MS = 2_000;
    static final int API_READ_MS = 3_000;
    static final int API_MAX_ATTEMPTS = 3;
    static final Duration API_RETRY_WINDOW = Duration.ofSeconds(5);
    static final long API_RETRY_PAUSE_MS = 250;
    static final int PUT_CONNECT_MS = 5_000;
    static final int PUT_READ_MS = 30_000;

    private OciClientSettings() {}

    /**
     * CreatePAR, ListPARs, DeletePAR, DeleteObject: small requests. At most 3 attempts (429, 5xx and timeouts are
     * retried by the SDK's default condition), none started after 5 s.
     */
    public static ClientConfiguration apiCalls() {
        return ClientConfiguration.builder()
                .connectionTimeoutMillis(API_CONNECT_MS)
                .readTimeoutMillis(API_READ_MS)
                .retryConfiguration(RetryConfiguration.builder()
                        .terminationStrategy(new BoundedTermination(API_MAX_ATTEMPTS, API_RETRY_WINDOW))
                        .delayStrategy(new FixedTimeDelayStrategy(API_RETRY_PAUSE_MS))
                        .build())
                .build();
    }

    /**
     * PutObject of up to ~22 MB from a file stream: one attempt (the stream cannot be rewound for a resend), 30 s to
     * wait for OCI's answer after the body. The VM's link sends 20 MB in a few seconds.
     */
    public static ClientConfiguration puts() {
        return ClientConfiguration.builder()
                .connectionTimeoutMillis(PUT_CONNECT_MS)
                .readTimeoutMillis(PUT_READ_MS)
                .retryConfiguration(RetryConfiguration.NO_RETRY_CONFIGURATION)
                .build();
    }

    /** The longest an API call can take if every attempt hangs until its timeouts. */
    public static Duration worstCaseApiCall() {
        return API_RETRY_WINDOW.plusMillis(API_RETRY_PAUSE_MS + API_CONNECT_MS + API_READ_MS);
    }

    /** Stops after {@code maxAttempts} attempts, or once {@code maxElapsed} has passed since the first one. */
    public record BoundedTermination(int maxAttempts, Duration maxElapsed) implements TerminationStrategy {

        @Override
        public boolean shouldTerminate(WaiterConfiguration.WaitContext context) {
            return shouldStop(context.getAttemptsMade(), context.getCurrentTime() - context.getStartTime());
        }

        public boolean shouldStop(int attemptsMade, long elapsedMillis) {
            return attemptsMade >= maxAttempts || elapsedMillis >= maxElapsed.toMillis();
        }
    }
}
