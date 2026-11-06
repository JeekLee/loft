package com.jeeklee.loft.moderation.application.service;

import com.jeeklee.loft.moderation.domain.model.ReportSubject;
import org.jspecify.annotations.Nullable;

/** Current studio metadata; reported version remains immutable even if the studio ended. */
public record ReportSubjectView(
        ReportSubject.Kind kind,
        @Nullable String studioId,
        @Nullable String studioName,
        @Nullable Integer floor,
        @Nullable Integer slot,
        @Nullable Long photoVersion,
        long currentPhotoVersion) {}
