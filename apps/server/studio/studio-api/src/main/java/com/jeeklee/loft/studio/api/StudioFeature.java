package com.jeeklee.loft.studio.api;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

/**
 * The bean exists only while {@code loft.features.studios=true} (parallel rule 11, M4 ruling R18): on in production
 * since the M4 final fix wave ({@code application.yml}: {@code LOFT_FEATURES_STUDIOS}, default true) and in the dev and
 * e2e profiles. Off, the studio endpoints are simply not mapped, so they answer 404 {@code COM-404} like any unknown
 * path.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@ConditionalOnProperty(prefix = "loft.features", name = "studios", havingValue = "true")
public @interface StudioFeature {}
