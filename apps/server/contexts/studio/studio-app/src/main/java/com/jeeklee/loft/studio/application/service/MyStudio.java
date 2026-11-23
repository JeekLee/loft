package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.studio.domain.model.application.StudioApplication;
import org.jspecify.annotations.Nullable;

/**
 * A user's own studio state: the active studio they own, or their pending application, or neither (never both:
 * submitting is refused while either exists, and approving ends the application).
 */
public record MyStudio(
        @Nullable StudioView studio, @Nullable StudioApplication pendingApplication) {}
