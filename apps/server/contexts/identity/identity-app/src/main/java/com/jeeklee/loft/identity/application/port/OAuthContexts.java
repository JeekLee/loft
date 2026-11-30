package com.jeeklee.loft.identity.application.port;

import com.jeeklee.loft.identity.application.dto.OAuthContext;
import java.util.Optional;

/** Digest-only lookup and binding. Missing, expired and already consumed contexts return empty. */
public interface OAuthContexts {
    void create(OAuthContext context);
    /** Atomically compare binding and consume once; a mismatch must leave the context untouched. */
    Optional<OAuthContext> consume(String stateDigest, String bindingDigest);

    default Optional<OAuthContext> consumeObserved(
            String stateDigest,
            String bindingDigest,
            java.util.function.Consumer<com.jeeklee.loft.identity.application.enums.OAuthContextResult> outcome) {
        var context = consume(stateDigest, bindingDigest);
        outcome.accept(
                context.isPresent()
                        ? com.jeeklee.loft.identity.application.enums.OAuthContextResult.OK
                        : com.jeeklee.loft.identity.application.enums.OAuthContextResult.MISSING);
        return context;
    }
}
