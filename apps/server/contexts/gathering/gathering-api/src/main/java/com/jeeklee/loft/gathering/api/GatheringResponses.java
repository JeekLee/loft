package com.jeeklee.loft.gathering.api;

import com.jeeklee.loft.gathering.domain.model.gathering.CancelReason;
import com.jeeklee.loft.gathering.domain.model.gathering.GatheringKind;
import com.jeeklee.loft.gathering.domain.model.gathering.GatheringState;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.jeeklee.loft.gathering.application.service.*;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.*;
import java.util.*;
import org.jspecify.annotations.Nullable;

public final class GatheringResponses {
    private GatheringResponses() {}

    @Schema(name = "GatheringItem")
    public record Item(
            String id,
            GatheringItem.VenueItem venue,
            boolean ownerIsFriend,
            GatheringKind kind,
            String title,
            String description,
            Instant startsAt,
            Instant endsAt,
            Instant scheduledEndsAt,
            GatheringState state,
            @Nullable CancelReason cancelReason,

            @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable
            Integer invitedCount,

            @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable
            Boolean notifyFriends,

            int version) {
        static Item of(GatheringItem g) {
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
        static Page of(GatheringQueries.Page p) {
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
            List<GatheringQueries.VenueCount> items,
            Instant serverNow,
            @Nullable Instant nextChangeAt) {
        static Venues of(GatheringQueries.Venues value) {
            return new Venues(value.items(), value.serverNow(), value.nextChangeAt());
        }
    }

    @Schema(name = "GatheringCreated")
    public record Created(Item gathering, int invitedCount) {}

    @Schema(name = "GatheringTakenDown")
    public record TakenDown(String id, GatheringState state, boolean takenDown) {}
}
