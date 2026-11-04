package com.jeeklee.loft.archfixture.playback.application;

import com.jeeklee.loft.archfixture.shared.FixtureShared;
import com.jeeklee.loft.archfixture.studio.domain.StudioId;

/** Allowed: playback → studio is in the allow-list and every BC may use shared. */
public record QueueUsesStudio(StudioId studioId, FixtureShared tag) {}
