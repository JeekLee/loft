package com.jeeklee.loft.api.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Unfinished features stay dark in production (parallel rule 11, M4 Ruling R18). Shipped defaults are set in
 * {@code application.yml}/production compose; dev and e2e profiles enable features for verification.
 *
 * @param notifications M20 inbox REST and push; application.yml defaults on since launch 2026-11-12
 * @param friends M16 friend presence, change hints and visits; application.yml defaults on since launch
 * @param studios M4 studios: studio entry over the socket, live notices, the FloorsChanged hint and studio doors on
 *     the floors (the realtime adapter); the studio HTTP endpoints read the same property
 * @param voice M3 voice (Ruling R17): VoiceAudibleSet frames on world sockets (the realtime adapter); the voice and
 *     moderation endpoints read the same property ({@code VoiceFeature}, {@code ModerationFeature})
 * @param perform M6 world stage, talkback and asymmetric hearing; off by default until the milestone ships
 * @param playback M5 playback (Ruling R16/R19): PlaybackState pushes and RequestPlayback answers on world sockets (the
 *     realtime adapter; off, every RequestPlayback gets the EMPTY state); the playback and upload endpoints read the
 *     same property
 */
@ConfigurationProperties("loft.features")
public record FeatureProperties(
        @DefaultValue("false") boolean studios,
        @DefaultValue("false") boolean voice,
        @DefaultValue("false") boolean playback,
        @DefaultValue("false") boolean perform,
        @DefaultValue("false") boolean friends,
        @DefaultValue("false") boolean notifications) {
    @org.springframework.boot.context.properties.bind.ConstructorBinding
    public FeatureProperties {}

    public FeatureProperties(boolean studios, boolean voice, boolean playback, boolean perform, boolean friends) {
        this(studios, voice, playback, perform, friends, false);
    }

    /** Legacy four-argument callers explicitly keep friends disabled; production binding uses application.yml. */
    public FeatureProperties(boolean studios, boolean voice, boolean playback, boolean perform) {
        this(studios, voice, playback, perform, false, false);
    }
}
