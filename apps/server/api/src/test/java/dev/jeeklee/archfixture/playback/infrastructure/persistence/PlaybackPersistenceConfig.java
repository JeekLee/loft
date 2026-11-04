package dev.jeeklee.archfixture.playback.infrastructure.persistence;

import org.springframework.boot.autoconfigure.domain.EntityScan;

/** Violation: no @Configuration (never registered) and no @EnableJpaRepositories. */
@EntityScan
public class PlaybackPersistenceConfig {}
