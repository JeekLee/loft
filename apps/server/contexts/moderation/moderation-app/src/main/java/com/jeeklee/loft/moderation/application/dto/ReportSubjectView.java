package com.jeeklee.loft.moderation.application.dto;

import com.jeeklee.loft.moderation.domain.model.report.ReportSubject;
import com.jeeklee.loft.moderation.domain.model.report.ReportedMessage;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

/**
 * Current studio metadata; reported version remains immutable even if the studio ended. A message report carries its
 * snapshot as filed ({@code message}, null for the other kinds).
 */
public record ReportSubjectView(
        @NonNull ReportSubject.Kind kind,
        @Nullable String studioId,
        @Nullable String studioName,
        @Nullable Integer floor,
        @Nullable Integer slot,
        @Nullable Long photoVersion,
        long currentPhotoVersion,
        @Nullable ReportedMessage message) {}
