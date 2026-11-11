package com.jeeklee.loft.playback.api;

import java.lang.annotation.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@ConditionalOnProperty(prefix = "loft.features", name = "studio-playlist", havingValue = "true")
public @interface StudioPlaylistFeature {}
