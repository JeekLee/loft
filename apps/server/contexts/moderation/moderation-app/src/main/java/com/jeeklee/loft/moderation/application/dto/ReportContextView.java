package com.jeeklee.loft.moderation.application.dto;

import com.jeeklee.loft.moderation.domain.model.report.ReportContext;
import java.time.Instant;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

public record ReportContextView(
        @Nullable String targetNickname,
        @NonNull Instant capturedAt,
        @Nullable String floorId,
        @Nullable ReportPositionView reporterPosition,
        @Nullable ReportPositionView targetPosition) {
    public static ReportContextView of(ReportContext c) {
        return new ReportContextView(
                c.targetNickname(),
                c.capturedAt(),
                c.floorId(),
                ReportPositionView.of(c.reporterPosition()),
                ReportPositionView.of(c.targetPosition()));
    }
}
