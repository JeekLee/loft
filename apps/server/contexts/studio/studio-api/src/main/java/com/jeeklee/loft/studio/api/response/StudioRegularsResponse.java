package com.jeeklee.loft.studio.api.response;

import com.jeeklee.loft.studio.application.service.StudioRegularsService;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

@Schema(name = "StudioRegulars")
public record StudioRegularsResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Regular> regulars,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "50")
        int max) {
    public static StudioRegularsResponse of(List<StudioRegularsService.Regular> regulars) {
        return new StudioRegularsResponse(
                regulars.stream()
                        .map(r -> new Regular(r.userId(), r.name(), r.tag(), r.addedAt()))
                        .toList(),
                com.jeeklee.loft.studio.domain.model.regulars.StudioRegulars.MAX);
    }

    @Schema(name = "StudioRegular")
    public record Regular(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String userId,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String name,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            String tag,

            @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
            Instant addedAt) {}
}
