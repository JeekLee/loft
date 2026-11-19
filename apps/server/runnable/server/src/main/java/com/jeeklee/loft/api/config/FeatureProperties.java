package com.jeeklee.loft.api.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** LiveKit switches and the independent M23 neon/events switches, dark until LAUNCH. */
@ConfigurationProperties("loft.features")
public record FeatureProperties(
        @DefaultValue("false") boolean voice,
        @DefaultValue("false") boolean perform,
        @DefaultValue("false") boolean messages,
        @DefaultValue("false") boolean studioNeon,
        @DefaultValue("false") boolean studioEvents) {
    @org.springframework.boot.context.properties.bind.ConstructorBinding
    public FeatureProperties {}

    public FeatureProperties(boolean voice, boolean perform, boolean messages, boolean studioNeon) {
        this(voice, perform, messages, studioNeon, false);
    }

    public FeatureProperties(boolean voice, boolean perform, boolean messages) {
        this(voice, perform, messages, false, false);
    }
}
