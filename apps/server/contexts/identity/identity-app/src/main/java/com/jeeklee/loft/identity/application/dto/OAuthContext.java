package com.jeeklee.loft.identity.application.dto;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.Instant;
import java.util.Base64;
import lombok.NonNull;

/** Secret-bearing Google authorization context; never serialize into an HTTP response. */
public record OAuthContext(
        @NonNull String stateDigest,
        @NonNull String verifier,
        @NonNull String nonce,
        @NonNull String bindingDigest,
        @NonNull String redirectUri,
        @NonNull Instant createdAt,
        @NonNull Instant expiresAt) {
    public OAuthContext {
        if (!stateDigest.matches("[0-9a-f]{64}")
                || !bindingDigest.matches("[0-9a-f]{64}")
                || !verifier.matches("[A-Za-z0-9_.~-]{43,128}")
                || !nonce.matches("[A-Za-z0-9_-]{32,128}")
                || !validRedirect(redirectUri)
                || !expiresAt.equals(createdAt.plusSeconds(600)))
            throw new IllegalArgumentException("Invalid OAuth context");
    }

    private static boolean validRedirect(String value) {
        if (value.length() > 2048) return false;
        try {
            var uri = java.net.URI.create(value);
            return ("https".equals(uri.getScheme()) || "http".equals(uri.getScheme()))
                    && uri.getHost() != null
                    && uri.getRawUserInfo() == null
                    && uri.getRawFragment() == null;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    public String challenge() {
        try {
            return Base64.getUrlEncoder()
                    .withoutPadding()
                    .encodeToString(
                            MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable");
        }
    }
    /** OIDC nonce is checked after Google verification; PKCE challenge is always S256. */
    public boolean matches(String expectedNonce, String expectedChallenge, String expectedRedirectUri) {
        return equal(nonce, expectedNonce)
                && equal(challenge(), expectedChallenge)
                && redirectUri.equals(expectedRedirectUri);
    }

    private static boolean equal(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.US_ASCII), b.getBytes(StandardCharsets.US_ASCII));
    }

    @Override
    public String toString() {
        return "OAuthContext[REDACTED]";
    }
}
