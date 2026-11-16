package com.jeeklee.loft.api.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * LiveKit-dependent runtime switches ({@code voice}, {@code perform}); launched product features are always available.
 * {@code messages} is the M22 milestone flag (ruling R4), removed once launched.
 */
@ConfigurationProperties("loft.features")
public record FeatureProperties(
        @DefaultValue("false") boolean voice,
        @DefaultValue("false") boolean perform,
        @DefaultValue("false") boolean messages) {}
