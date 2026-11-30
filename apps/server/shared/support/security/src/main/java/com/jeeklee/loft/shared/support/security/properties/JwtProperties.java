package com.jeeklee.loft.shared.support.security.properties;

import java.time.Duration;
import java.util.*;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.jspecify.annotations.Nullable;

/** Explicitly constructed by future composition wiring; no mandatory production binding in J1. */
public final class JwtProperties {
    private final String activeKid;
    private final Map<String, SecretKey> keys;
    private final Duration skew;

    public JwtProperties(
            String activeKid,
            String activeSecretBase64,
            @Nullable String previousKid,
            @Nullable String previousSecretBase64,
            Duration skew) {
        if (activeKid.isBlank() || skew.isNegative() || skew.compareTo(Duration.ofSeconds(30)) > 0)
            throw new IllegalArgumentException("Invalid JWT configuration");
        Map<String, SecretKey> configured = new HashMap<>();
        configured.put(activeKid, key(activeSecretBase64));
        if ((previousKid == null) != (previousSecretBase64 == null))
            throw new IllegalArgumentException("Incomplete previous key");
        if (previousKid != null && previousSecretBase64 != null) {
            if (previousKid.isBlank() || previousKid.equals(activeKid))
                throw new IllegalArgumentException("Invalid previous kid");
            configured.put(previousKid, key(previousSecretBase64));
        }
        this.activeKid = activeKid;
        this.keys = Map.copyOf(configured);
        this.skew = skew;
    }

    private static SecretKey key(String encoded) {
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(encoded);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Invalid JWT key encoding");
        }
        if (bytes.length < 32) throw new IllegalArgumentException("JWT key must be at least 256 bits");
        return new SecretKeySpec(bytes, "HmacSHA256");
    }

    public String activeKid() {
        return activeKid;
    }

    public SecretKey activeKey() {
        return Objects.requireNonNull(keys.get(activeKid));
    }

    public @Nullable SecretKey verificationKey(String kid) {
        return keys.get(kid);
    }

    public Duration skew() {
        return skew;
    }

    @Override
    public String toString() {
        return "JwtProperties[keys=REDACTED]";
    }
}
