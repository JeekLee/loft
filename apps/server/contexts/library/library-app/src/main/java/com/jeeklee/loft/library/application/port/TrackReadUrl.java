package com.jeeklee.loft.library.application.port;

import java.net.URI;
import java.time.Instant;
import java.util.Objects;

/**
 * A short-lived read URL and when it stops working. The expiry is the store's (an adapter may hand out a cached URL
 * with less time left than asked for), so callers never compute it themselves.
 */
public record TrackReadUrl(URI uri, Instant expiresAt) {

    public TrackReadUrl {
        Objects.requireNonNull(uri, "uri");
        Objects.requireNonNull(expiresAt, "expiresAt");
    }
}
