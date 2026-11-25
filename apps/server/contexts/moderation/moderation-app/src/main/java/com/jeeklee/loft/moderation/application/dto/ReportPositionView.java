package com.jeeklee.loft.moderation.application.dto;

import com.jeeklee.loft.moderation.domain.model.report.ContextPosition;
import org.jspecify.annotations.Nullable;

public record ReportPositionView(double x, double y) {
    public static @Nullable ReportPositionView of(@Nullable ContextPosition p) {
        return p == null ? null : new ReportPositionView(p.x(), p.y());
    }
}
