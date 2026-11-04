package com.jeeklee.loft.voice.application;

/**
 * The M3 feature flag (parallel rule 11, Ruling R17) as voice reads it: the same property as moderation's {@code
 * ModerationFeature.PROPERTY} (one switch for the milestone; each BC names it in its own module because BCs cannot
 * share code). Off by default in {@code application.yml} (a bare jar without LiveKit starts); production turns it on through
 * {@code compose.prod.yml} (M3 ruling R24), and the {@code dev} and {@code e2e} profiles and tests turn it on. When off, no voice bean exists: {@code POST /api/voice/token} is an unknown path (404 {@code COM-404}) and
 * nothing talks to LiveKit.
 */
public final class VoiceFeature {

    /** Boolean property; {@code true} turns voice on. */
    public static final String ENABLED_PROPERTY = "loft.features.voice";

    private VoiceFeature() {}
}
