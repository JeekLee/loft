package com.jeeklee.loft.studio.api;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

/**
 * The bean exists only while {@code loft.features.studios=true}: off in production ({@code application.yml}), on in
 * the dev and e2e profiles (parallel rule 11, M4 ruling R18). Off, the studio endpoints are simply not mapped, so
 * they answer 404 {@code COM-404} like any unknown path. M4 S8 turns it on before the deploy.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@ConditionalOnProperty(prefix = "loft.features", name = "studios", havingValue = "true")
public @interface StudioFeature {}
