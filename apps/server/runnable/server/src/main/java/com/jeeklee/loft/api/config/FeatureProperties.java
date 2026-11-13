package com.jeeklee.loft.api.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** LiveKit-dependent runtime switches; launched product features are always available. */
@ConfigurationProperties("loft.features")
public record FeatureProperties(
        @DefaultValue("false") boolean voice,
        @DefaultValue("false") boolean perform) {}
