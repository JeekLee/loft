package com.jeeklee.archfixture.playback.infrastructure.config;

import org.springframework.boot.autoconfigure.domain.EntityScan;

/** Violation: no @Configuration (never registered) and no @EnableJpaRepositories. */
@EntityScan
public class PlaybackJpaConfig {}
