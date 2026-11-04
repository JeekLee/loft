package com.jeeklee.loft.voice.application.port;

import java.util.Optional;

/**
 * What voice needs to know about the world, in voice's own terms (CONTEXT_MAP: voice → world). Implemented in
 * {@code voice-infra} against world's application layer. Blocking (may read the database).
 */
public interface VoiceDirectory {

    /** The world (building) whose room everyone joins. */
    String worldId();

    /** The nickname name (no tag) of a user, or empty when the account is gone or not onboarded. */
    Optional<String> displayName(String userId);
}
