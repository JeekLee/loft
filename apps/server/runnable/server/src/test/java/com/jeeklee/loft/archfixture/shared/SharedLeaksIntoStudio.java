package com.jeeklee.loft.archfixture.shared;

import com.jeeklee.loft.archfixture.studio.domain.StudioId;

/** Violation: {@code shared} must not depend on any bounded context. */
public record SharedLeaksIntoStudio(StudioId studioId) {}
