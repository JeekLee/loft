package com.jeeklee.loft.identity.application.port;

import com.jeeklee.loft.identity.application.dto.OAuthContext;
import java.util.Optional;

/** Digest-only lookup and binding. Missing, expired and already consumed contexts return empty. */
public interface OAuthContexts {
    void create(OAuthContext context);
    /** Atomically compare binding and consume once; a mismatch must leave the context untouched. */
    Optional<OAuthContext> consume(String stateDigest, String bindingDigest);
}
