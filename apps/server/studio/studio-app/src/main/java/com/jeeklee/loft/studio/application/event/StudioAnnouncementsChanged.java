package com.jeeklee.loft.studio.application.event;

import com.jeeklee.loft.studio.domain.model.StudioId;

/** Re-read committed directory state through StudioEventRelay. */
public record StudioAnnouncementsChanged(StudioId studioId) {}
