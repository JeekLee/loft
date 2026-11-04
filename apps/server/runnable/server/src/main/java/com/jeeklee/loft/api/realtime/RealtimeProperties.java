package com.jeeklee.loft.api.realtime;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

/**
 * Per-socket send limits and the session sweep interval ({@code loft.realtime.*}; {@code allowed-origins} is read
 * by {@link RealtimeWebSocketConfig}).
 *
 * @param sendTimeLimit how long one send may block before the socket counts as stalled ({@link
 *     RealtimeConnections}, M1 review m5)
 * @param sendBufferSizeLimit how much may queue behind a blocked send before the socket counts as too slow
 * @param sessionCheckInterval how often {@link RealtimeSessionSweep} re-checks the login behind every open socket
 */
@ConfigurationProperties("loft.realtime")
public record RealtimeProperties(
        @DefaultValue("5s") Duration sendTimeLimit,
        @DefaultValue("512KB") DataSize sendBufferSizeLimit,
        @DefaultValue("60s") Duration sessionCheckInterval) {

    /** The defaults, for tests that build the realtime classes by hand. */
    public static RealtimeProperties defaults() {
        return new RealtimeProperties(Duration.ofSeconds(5), DataSize.ofKilobytes(512), Duration.ofSeconds(60));
    }
}
