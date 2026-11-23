package com.jeeklee.loft.moderation.api.response;

import com.jeeklee.loft.moderation.domain.model.report.ContextPosition;
import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/** A foot position in world pixels. */
@Schema(name = "ReportContextPosition")
public record ContextPositionResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double x,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double y) {

    static @Nullable ContextPositionResponse of(@Nullable ContextPosition position) {
        return position == null ? null : new ContextPositionResponse(position.x(), position.y());
    }
}
