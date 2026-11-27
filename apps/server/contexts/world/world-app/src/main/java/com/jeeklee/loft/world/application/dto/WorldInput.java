package com.jeeklee.loft.world.application.dto;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

/** Primitive inbound contract; protocol, actor and domain types stay behind this boundary. */
public sealed interface WorldInput {
    record Point(int x, int y) {}

    record ProfileData(
            @NonNull String displayName,
            @NonNull String tag,
            @NonNull String skin,
            @NonNull String hairStyle,
            @NonNull String hairColor,
            @NonNull String outfit,
            @NonNull String accessory) {}

    record StudioData(
            @NonNull String studioId,
            @NonNull String name,
            @Nullable String owner,
            boolean locked,
            @NonNull String floor,
            int slot,
            @NonNull String kind,
            @NonNull String plateColor,
            @NonNull String intro,
            long photoVersion,
            @NonNull String design,
            long announcementsRevision,
            long lockVersion) {}

    record Location(
            @NonNull String floor,
            @Nullable String room,
            @NonNull Point position,
            boolean connected,
            boolean away,
            @Nullable Performing performing) {}

    record Performing(int floor, int slot) {}

    record Space(@Nullable String studioId) {}

    record PrepareStudioEntry(
            @NonNull String userId,
            @NonNull String connection,
            @NonNull CompletableFuture<Boolean> ready) implements WorldInput {}

    record KickFromStudio(
            @NonNull String userId,
            @NonNull String connection,
            @NonNull String target,
            int banMinutes) implements WorldInput {}

    record KickPersisted(
            @NonNull KickFromStudio request, @NonNull String studioId, long attempt, long banUntilMs, boolean success)
            implements WorldInput {}

    record Join(
            @NonNull String userId,
            @NonNull ProfileData profile,
            @NonNull String connection,
            @Nullable Set<String> blocked)
            implements WorldInput {
        public Join {
            blocked = blocked == null ? null : Set.copyOf(blocked);
        }
    }

    record SetAway(@NonNull String userId, @NonNull String connection, boolean away) implements WorldInput {}

    record Disconnect(@NonNull String userId, @NonNull String connection, boolean leaving, boolean revoked)
            implements WorldInput {}

    record Leave(@NonNull String userId) implements WorldInput {}

    record Move(
            @NonNull String userId,
            @NonNull String connection,
            @NonNull Point position,
            @Nullable String facing,
            boolean moving,
            long inputSeq)
            implements WorldInput {}

    record UseElevator(
            @NonNull String userId,
            @NonNull String connection,
            @NonNull String floor) implements WorldInput {}

    record SendChat(
            @NonNull String userId,
            @NonNull String connection,
            @NonNull String text) implements WorldInput {}

    record SendEmote(
            @NonNull String userId,
            @NonNull String connection,
            @NonNull String kind) implements WorldInput {}

    record Sit(
            @NonNull String userId,
            @NonNull String connection,
            @NonNull String seatId) implements WorldInput {}

    record Stand(@NonNull String userId, @NonNull String connection) implements WorldInput {}

    record RequestSnapshot(@NonNull String userId, @NonNull String connection) implements WorldInput {}

    record ListFloors(@NonNull String connection) implements WorldInput {}

    record UpdateProfile(@NonNull String userId, @NonNull ProfileData profile) implements WorldInput {}

    record SetBlocks(@NonNull String userId, @NonNull Set<String> blocked) implements WorldInput {
        public SetBlocks {
            blocked = Set.copyOf(blocked);
        }
    }

    record AddBlock(@NonNull String blocker, @NonNull String blocked) implements WorldInput {}

    record RemoveBlock(@NonNull String blocker, @NonNull String blocked) implements WorldInput {}

    /** Answered on the actor thread; dependent callbacks must only record or hand off, never perform I/O. */
    record Locate(
            @NonNull Set<String> participants, @NonNull CompletableFuture<Map<String, Location>> answer)
            implements WorldInput {
        public Locate {
            participants = Set.copyOf(participants);
        }
    }

    record LoadDirectory(
            @NonNull List<StudioData> studios, @NonNull List<String> floors) implements WorldInput {
        public LoadDirectory {
            studios = List.copyOf(studios);
            floors = List.copyOf(floors);
        }
    }

    record StudioChanged(@NonNull StudioData studio) implements WorldInput {}

    record StudioClosed(@NonNull String studioId) implements WorldInput {}

    record FloorAdded(@NonNull String floor) implements WorldInput {}

    record EnterStudio(
            @NonNull String userId,
            @NonNull String connection,
            @NonNull String studioId,
            @NonNull EntryGrant grant) implements WorldInput {}

    record VisitStudio(
            @NonNull String userId,
            @NonNull String connection,
            @NonNull String studioId,
            @NonNull EntryGrant grant) implements WorldInput {}

    record LeaveStudio(@NonNull String userId, @NonNull String connection) implements WorldInput {}

    record BeginStage(
            @NonNull String studioId,
            @NonNull String itemId,
            @NonNull String performer) implements WorldInput {}

    record SetStudioSign(@NonNull String studioId, @NonNull String sign) implements WorldInput {}

    record EndStage(@NonNull String studioId, @NonNull String itemId) implements WorldInput {}

    record TalkbackHold(@NonNull String userId, @NonNull String connection, boolean holding) implements WorldInput {}

    record SetTalkbackEnabled(
            @NonNull String userId, @NonNull String connection, boolean enabled) implements WorldInput {}

    record Tick() implements WorldInput {}

    record PeriodicCheck() implements WorldInput {}
}
