package com.jeeklee.loft.voice.application;

/**
 * The voice feature flag (parallel rule 11, Ruling R17). Off by default (production) until M3's final PR; on in the
 * {@code dev} and {@code e2e} profiles and in tests. When off, no voice bean exists: {@code POST /api/voice/token}
 * answers 404 {@code VOC-001} and nothing talks to LiveKit.
 */
public final class VoiceFeature {

    /** Boolean property; {@code true} turns voice on. */
    public static final String ENABLED_PROPERTY = "loft.features.voice";

    private VoiceFeature() {}
}
