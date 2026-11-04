package com.jeeklee.loft.upload.application.port;

import java.net.URI;
import java.time.Instant;
import java.util.Objects;

/**
 * A short-lived read URL and when it stops working. The expiry is the store's (an adapter may hand out a cached URL
 * with less time left than asked for), so callers never compute it themselves.
 */
public record ReadUrl(URI uri, Instant expiresAt) {

    public ReadUrl {
        Objects.requireNonNull(uri, "uri");
        Objects.requireNonNull(expiresAt, "expiresAt");
    }
}
