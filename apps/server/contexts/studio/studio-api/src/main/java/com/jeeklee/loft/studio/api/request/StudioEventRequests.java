package com.jeeklee.loft.studio.api.request;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.*;
import java.util.*;
import org.jspecify.annotations.Nullable;

public final class StudioEventRequests {
    private StudioEventRequests() {}

    @Schema(name = "GatheringForm")
    public record Form(
            @Nullable String title,
            @Nullable String kind,
            @Nullable String description,
            @Nullable String date,
            @Nullable String start,
            @Nullable String end,
            @Nullable Boolean notifyFriends,
            @Nullable String clientId,
            @Nullable Integer version) {
        public com.jeeklee.loft.studio.application.dto.StudioEventForm form() {
            return new com.jeeklee.loft.studio.application.dto.StudioEventForm(
                    title, kind, description, date, start, end, notifyFriends, clientId, version);
        }
    }

    @Schema(name = "GatheringVersion")
    public record Version(@Nullable Integer version) {
        public int expected() {
            return com.jeeklee.loft.studio.application.dto.StudioEventForm.expected(version);
        }
    }
}
