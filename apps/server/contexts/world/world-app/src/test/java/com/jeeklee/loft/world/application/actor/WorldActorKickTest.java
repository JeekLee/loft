package com.jeeklee.loft.world.application.actor;

import static com.jeeklee.loft.world.application.support.WorldFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.world.application.dto.EntryGrant;
import com.jeeklee.loft.world.application.dto.RoomId;
import com.jeeklee.loft.world.application.dto.WorldCommand;
import com.jeeklee.loft.world.application.port.*;
import com.jeeklee.loft.world.domain.event.*;
import com.jeeklee.loft.world.domain.exception.StudioEntryError;
import com.jeeklee.loft.world.domain.model.common.Facing;
import com.jeeklee.loft.world.domain.model.studio.StudioExitReason;
import java.time.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

class WorldActorKickTest extends WorldActorTestBase {
    final List<CompletableFuture<Instant>> writes = new ArrayList<>();

    void setupRoom() {
        actor = new WorldActor(
                settings,
                maps(),
                outbox,
                connections,
                scheduler,
                clock,
                Runnable::run,
                WorldMetrics.NONE,
                Runnable::run,
                false,
                (studio, target, minutes) -> {
                    var write = new CompletableFuture<Instant>();
                    writes.add(write);
                    return write;
                });
        actor.start();
        actor.tell(new WorldCommand.LoadDirectory(
                List.of(studio("s2", 2, 2, user(1)), publicStudio(2)), List.of(FLOOR_2)));
        for (int i = 1; i <= 3; i++) {
            String c = "c" + i;
            join(i, c);
            walk(i, c, 48, 176);
            advance(Duration.ofSeconds(1));
            actor.tell(new WorldCommand.UseElevator(user(i), conn(c), FLOOR_2));
        }
        enter(1);
        enter(2);
        outbox.clear();
    }

    void enter(int i) {
        actor.tell(new WorldCommand.EnterStudio(user(i), conn("c" + i), "s2", EntryGrant.NONE));
    }

    void kick(int owner, int target, int minutes) {
        actor.tell(new WorldCommand.KickFromStudio(user(owner), conn("c" + owner), user(target), minutes));
    }

    @Test
    void entryPreflightRefusesRequestsIssuedWhileInsideBeforeAnyAdmissionWork() {
        setupRoom();
        var ready = new CompletableFuture<Boolean>();
        actor.tell(new WorldCommand.PrepareStudioEntry(user(2), conn("c2"), ready));
        assertThat(ready.join()).isFalse();
        assertThat(lastReplyTo("c2")).isEqualTo(new WorldReply.Rejected(StudioEntryError.WRONG_PLACE));
        var outside = new CompletableFuture<Boolean>();
        actor.tell(new WorldCommand.PrepareStudioEntry(user(3), conn("c3"), outside));
        assertThat(outside.join()).isTrue();
    }

    @Test
    void refusesNonOwnerSelfOutsideAndInvalidMinutes() {
        setupRoom();
        kick(2, 1, 10);
        assertThat(lastReplyTo("c2")).isEqualTo(new WorldReply.Rejected(StudioEntryError.INVALID_KICK));
        kick(1, 1, 10);
        assertThat(lastReplyTo("c1")).isEqualTo(new WorldReply.Rejected(StudioEntryError.INVALID_KICK));
        kick(1, 3, 10);
        assertThat(lastReplyTo("c1")).isEqualTo(new WorldReply.Rejected(StudioEntryError.INVALID_KICK));
        kick(1, 2, 11);
        assertThat(lastReplyTo("c1")).isEqualTo(new WorldReply.Rejected(StudioEntryError.INVALID_BAN_MINUTES));
        assertThat(writes).isEmpty();
    }

    @Test
    void publicStudioCannotKick() {
        actor.tell(new WorldCommand.LoadDirectory(List.of(publicStudio(2)), List.of(FLOOR_2)));
        join(1, "c1");
        join(2, "c2");
        actor.tell(new WorldCommand.EnterStudio(user(1), conn("c1"), "public-2", EntryGrant.NONE));
        actor.tell(new WorldCommand.EnterStudio(user(2), conn("c2"), "public-2", EntryGrant.NONE));
        kick(1, 2, 0);
        assertThat(lastReplyTo("c1")).isEqualTo(new WorldReply.Rejected(StudioEntryError.INVALID_KICK));
    }

    @Test
    void persistsBeforeMovingAndSendsKickedSnapshotAndBothBroadcasts() {
        setupRoom();
        kick(1, 2, 10);
        assertThat(actor.roomMembership().roomOf(user(2))).contains(new RoomId("s2"));
        assertThat(repliesTo("c2")).isEmpty();
        assertThat(writes).hasSize(1);
        Instant until = clock.instant().plusSeconds(600);
        writes.getFirst().complete(until);
        assertThat(lastReplyTo("c1")).isEqualTo(new WorldReply.KickResult(user(2).value()));
        var exit = (WorldReply.StudioExited) lastReplyTo("c2");
        assertThat(exit.reason()).isEqualTo(StudioExitReason.KICKED);
        assertThat(exit.banUntilMs()).isEqualTo(until.toEpochMilli());
        assertThat(presenceOf(exit.snapshot(), 2).position()).isEqualTo(doorCell(2));
        assertThat(presenceOf(exit.snapshot(), 2).facing()).isEqualTo(Facing.DOWN);
        assertThat(actor.roomMembership().roomOf(user(2))).isEmpty();
        assertThat(eventsTo("c1", FloorEvent.PresenceLeft.class))
                .extracting(FloorEvent.PresenceLeft::userId)
                .contains(user(2));
        assertThat(eventsTo("c3", FloorEvent.PresenceJoined.class))
                .extracting(e -> e.presence().userId())
                .contains(user(2));
    }

    @Test
    void failedPersistenceNeverMovesTarget() {
        setupRoom();
        kick(1, 2, 30);
        writes.getFirst().completeExceptionally(new IllegalStateException("offline"));
        assertThat(actor.roomMembership().roomOf(user(2))).contains(new RoomId("s2"));
        assertThat(lastReplyTo("c1")).isEqualTo(new WorldReply.Rejected(StudioEntryError.INVALID_KICK));
        assertThat(repliesTo("c2")).isEmpty();
    }

    @Test
    void targetLeavingBeforePersistenceIsNeverMovedAgain() {
        setupRoom();
        kick(1, 2, 60);
        walk(2, "c2", 48, 48);
        actor.tell(new WorldCommand.LeaveStudio(user(2), conn("c2")));
        outbox.clear();
        writes.getFirst().complete(clock.instant().plusSeconds(3600));
        assertThat(repliesTo("c2")).isEmpty();
        assertThat(lastReplyTo("c1")).isEqualTo(new WorldReply.Rejected(StudioEntryError.INVALID_KICK));
    }

    @Test
    void returningToTheSameRoomBeforeCompletionDoesNotKickANewVisit() {
        setupRoom();
        kick(1, 2, 60);
        walk(2, "c2", 48, 48);
        actor.tell(new WorldCommand.LeaveStudio(user(2), conn("c2")));
        enter(2);
        outbox.clear();
        writes.getFirst().complete(clock.instant().plusSeconds(3600));
        assertThat(actor.roomMembership().roomOf(user(2))).contains(new RoomId("s2"));
        assertThat(repliesTo("c2")).isEmpty();
    }

    @Test
    void kickBudgetIsTenPerMinutePerOwner() {
        setupRoom();
        for (int i = 0; i < 10; i++) {
            kick(1, 2, 0);
            if (i < 9) enter(2);
        }
        enter(2);
        kick(1, 2, 0);
        assertThat(lastReplyTo("c1")).isEqualTo(new WorldReply.Rejected(StudioEntryError.KICK_RATE_LIMITED));
        advance(Duration.ofMinutes(1));
        kick(1, 2, 0);
        assertThat(lastReplyTo("c1")).isInstanceOf(WorldReply.KickResult.class);
    }
}
