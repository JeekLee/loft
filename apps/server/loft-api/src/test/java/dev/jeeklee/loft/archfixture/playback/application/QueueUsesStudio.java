package dev.jeeklee.loft.archfixture.playback.application;

import dev.jeeklee.loft.archfixture.shared.FixtureShared;
import dev.jeeklee.loft.archfixture.studio.domain.StudioId;

/** Allowed: playback → studio is in the allow-list and every BC may use shared. */
public record QueueUsesStudio(StudioId studioId, FixtureShared tag) {}
