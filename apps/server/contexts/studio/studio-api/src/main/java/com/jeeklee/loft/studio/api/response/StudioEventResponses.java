package com.jeeklee.loft.studio.api.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.jeeklee.loft.studio.application.dto.StudioEventItem;
import com.jeeklee.loft.studio.application.service.*;
import com.jeeklee.loft.studio.domain.model.event.CancelReason;
import com.jeeklee.loft.studio.domain.model.event.StudioEventKind;
import com.jeeklee.loft.studio.domain.model.event.StudioEventState;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.*;
import java.util.*;
import org.jspecify.annotations.Nullable;

public final class StudioEventResponses {
    private StudioEventResponses() {}

    @Schema(name = "GatheringItem")
    public record Item(
            String id,
            StudioEventItem.VenueItem venue,
            boolean ownerIsFriend,
            StudioEventKind kind,
            String title,
            String description,
            Instant startsAt,
            Instant endsAt,
            Instant scheduledEndsAt,
            StudioEventState state,
            @Nullable CancelReason cancelReason,

            @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable
            Integer invitedCount,

            @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable
            Boolean notifyFriends,

            int version) {
        public static Item of(StudioEventItem g) {
            return new Item(
                    g.id(),
                    g.venue(),
                    g.ownerIsFriend(),
                    g.kind(),
                    g.title(),
                    g.description(),
                    g.startsAt(),
                    g.endsAt(),
                    g.scheduledEndsAt(),
                    g.state(),
                    g.cancelReason(),
                    g.invitedCount(),
                    g.notifyFriends(),
                    g.version());
        }
    }

    @Schema(name = "GatheringPage")
    public record Page(
            List<Item> items,
            Instant serverNow,
            @Nullable Instant nextChangeAt,

            @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable
            Integer scheduledCount,

            @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable
            Integer maxScheduled,

            @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable
            Integer pastCount,

            @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable
            Integer friendCount) {
        public static Page of(StudioEventQueries.Page p) {
            return new Page(
                    p.items().stream().map(Item::of).toList(),
                    p.serverNow(),
                    p.nextChangeAt(),
                    p.scheduledCount(),
                    p.maxScheduled(),
                    p.pastCount(),
                    p.friendCount());
        }
    }

    @Schema(name = "AdminGatheringVenues")
    public record Venues(
            List<StudioEventQueries.VenueCount> items,
            Instant serverNow,
            @Nullable Instant nextChangeAt) {
        public static Venues of(StudioEventQueries.Venues value) {
            return new Venues(value.items(), value.serverNow(), value.nextChangeAt());
        }
    }

    @Schema(name = "GatheringCreated")
    public record Created(Item gathering, int invitedCount) {}

    @Schema(name = "GatheringTakenDown")
    public record TakenDown(String id, StudioEventState state, boolean takenDown) {}
}
