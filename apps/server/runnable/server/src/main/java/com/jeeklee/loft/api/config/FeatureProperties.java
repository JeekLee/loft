package com.jeeklee.loft.api.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Unfinished features stay dark in production (parallel rule 11, M4 Ruling R18): {@code loft.features.*} is false in
 * {@code application.yml} and on in the dev and e2e profiles.
 *
 * @param studios M4 studios: studio entry over the socket, live notices, the FloorsChanged hint and studio doors on
 *     the floors (the realtime adapter); the studio HTTP endpoints read the same property
 */
@ConfigurationProperties("loft.features")
public record FeatureProperties(@DefaultValue("false") boolean studios) {}
