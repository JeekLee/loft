package com.jeeklee.loft.playback.api;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

/**
 * The bean exists only while {@code loft.features.playback=true} (parallel rule 11, M5 ruling R16): off in
 * production until the M5 final fix wave ({@code application.yml}: {@code LOFT_FEATURES_PLAYBACK}, default false), on
 * in the dev and e2e profiles and the integration tests. Off, the playback endpoints are simply not mapped, so they
 * answer 404 {@code COM-404} like any unknown path ({@code /api/admin/**} is still refused to non-admins first).
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@ConditionalOnProperty(prefix = "loft.features", name = "playback", havingValue = "true")
public @interface PlaybackFeature {}
