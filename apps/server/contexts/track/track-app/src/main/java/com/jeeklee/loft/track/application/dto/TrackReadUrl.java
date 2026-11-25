package com.jeeklee.loft.track.application.dto;

import java.net.URI;
import java.time.Instant;
import lombok.NonNull;

/**
 * A short-lived read URL and when it stops working. The expiry is the store's (an adapter may hand out a cached URL
 * with less time left than asked for), so callers never compute it themselves.
 */
public record TrackReadUrl(@NonNull URI uri, @NonNull Instant expiresAt) {}
