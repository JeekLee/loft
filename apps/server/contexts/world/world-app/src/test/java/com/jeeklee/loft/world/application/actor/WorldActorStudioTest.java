package com.jeeklee.loft.world.application.actor;

import static com.jeeklee.loft.world.application.support.WorldFixtures.FAR;
import static com.jeeklee.loft.world.application.support.WorldFixtures.FLOOR_1;
import static com.jeeklee.loft.world.application.support.WorldFixtures.FLOOR_2;
import static com.jeeklee.loft.world.application.support.WorldFixtures.conn;
import static com.jeeklee.loft.world.application.support.WorldFixtures.doorCell;
import static com.jeeklee.loft.world.application.support.WorldFixtures.locked;
import static com.jeeklee.loft.world.application.support.WorldFixtures.publicStudio;
import static com.jeeklee.loft.world.application.support.WorldFixtures.studio;
import static com.jeeklee.loft.world.application.support.WorldFixtures.user;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.shared.exception.ErrorCode;
import com.jeeklee.loft.world.application.command.EntryGrant;
import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.application.port.FloorBroadcast;
import com.jeeklee.loft.world.application.port.RoomId;
import com.jeeklee.loft.world.domain.event.FloorEvent;
import com.jeeklee.loft.world.domain.event.WorldReply;
import com.jeeklee.loft.world.domain.exception.StudioEntryError;
import com.jeeklee.loft.world.domain.exception.WorldErrorCode;
import com.jeeklee.loft.world.domain.model.presence.EmoteKind;
import com.jeeklee.loft.world.domain.model.common.Facing;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.floor.FloorSnapshot;
import com.jeeklee.loft.world.domain.model.floor.FloorSummary;
import com.jeeklee.loft.world.domain.model.presence.LeaveReason;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.presence.Presence;
import com.jeeklee.loft.world.domain.model.studio.StudioEntry;
import com.jeeklee.loft.world.domain.model.studio.StudioExitReason;
import com.jeeklee.loft.world.domain.model.studio.StudioSlot;
import com.jeeklee.loft.world.domain.model.studio.StudioSlotState;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Studio rooms inside the world actor (M4 S4): entry, scope, capacity, lock, exit, close, floors, hearing. */
class WorldActorStudioTest extends WorldActorTestBase {

    @Test
    void announcementRevisionUpdatesRoomAndSnapshotWithoutRelayoutOrCorridorDoorEvent() {
        var entry = studio("announcements", 2, 2, user(1));
        load(entry);
        join(1, "a");
        ride(1, "a", FLOOR_2);
        enter(1, "a", entry.studioId());
        var before = freshSnapshot(1, "a");
        var i = entry.info();
        var revised = new com.jeeklee.loft.world.domain.model.studio.StudioInfo(
                i.studioId(),
                i.name(),
                i.owner(),
                i.locked(),
                i.floor(),
                i.slot(),
                i.kind(),
                i.plateColor(),
                i.intro(),
                i.photoVersion(),
                i.design(),
                7);
        outbox.clear();
        actor.tell(new WorldCommand.StudioChanged(new StudioEntry(revised, entry.lockVersion())));
        assertThat(eventsTo("a", FloorEvent.StudioUpdated.class))
                .singleElement()
                .satisfies(e -> assertThat(e.studio().announcementsRevision()).isEqualTo(7));
        assertThat(outbox.broadcasts()).noneMatch(b -> b.event() instanceof FloorEvent.SlotUpdated);
        assertThat(repliesTo("a")).noneMatch(WorldReply.StudioRedesigned.class::isInstance);
        var after = freshSnapshot(1, "a");
        assertThat(after.studio()).isEqualTo(revised);
        assertThat(after.presences()).isEqualTo(before.presences());
        assertThat(after.floor()).isEqualTo(before.floor());
    }

    private static final RoomId PUBLIC_2 = new RoomId("public-2");

    private void load(StudioEntry... studios) {
        actor.tell(new WorldCommand.LoadDirectory(List.of(studios), List.of(FLOOR_2)));
    }

    private void enter(int user, String connection, String studioId, EntryGrant grant) {
        actor.tell(new WorldCommand.EnterStudio(user(user), conn(connection), studioId, grant));
    }

    private void enter(int user, String connection, String studioId) {
        enter(user, connection, studioId, EntryGrant.NONE);
    }

    private void leave(int user, String connection) {
        actor.tell(new WorldCommand.LeaveStudio(user(user), conn(connection)));
    }

    /** Walks to the elevator and rides to {@code floor}; arrives on a spawn within reach of door slot 2. */
    private void ride(int user, String connection, FloorId floor) {
        walk(user, connection, 48, 176);
        advance(Duration.ofSeconds(1));
        actor.tell(new WorldCommand.UseElevator(user(user), conn(connection), floor));
        assertThat(lastReplyTo(connection)).isInstanceOf(WorldReply.FloorChanged.class);
    }

    private WorldReply.StudioEntered entered(String connection) {
        assertThat(lastReplyTo(connection)).isInstanceOf(WorldReply.StudioEntered.class);
        return (WorldReply.StudioEntered) lastReplyTo(connection);
    }

    private WorldReply.StudioExited exited(String connection) {
        assertThat(lastReplyTo(connection)).isInstanceOf(WorldReply.StudioExited.class);
        return (WorldReply.StudioExited) lastReplyTo(connection);
    }

    private void assertRejected(String connection, ErrorCode code) {
        assertThat(lastReplyTo(connection)).isEqualTo(new WorldReply.Rejected(code));
    }

    private List<FloorBroadcast> roomBroadcasts(String studioId) {
        return outbox.broadcasts().stream()
                .filter(b -> b.room() != null && b.room().studioId().equals(studioId))
                .toList();
    }

    private List<FloorEvent> floorEventsTo(String connection) {
        return outbox.receivedBy(conn(connection)).stream()
                .filter(d -> d instanceof com.jeeklee.loft.world.application.support.RecordingOutbox.Event e
                        && e.broadcast().room() == null)
                .map(d -> ((com.jeeklee.loft.world.application.support.RecordingOutbox.Event) d).event())
                .toList();
    }

    private List<FloorEvent> roomEventsTo(String connection) {
        return outbox.receivedBy(conn(connection)).stream()
                .filter(d -> d instanceof com.jeeklee.loft.world.application.support.RecordingOutbox.Event e
                        && e.broadcast().room() != null)
                .map(d -> ((com.jeeklee.loft.world.application.support.RecordingOutbox.Event) d).event())
                .toList();
    }

    private static boolean from(FloorEvent event, int user) {
        return switch (event) {
            case FloorEvent.ChatBubble e -> e.userId().equals(user(user));
            case FloorEvent.EmoteShown e -> e.userId().equals(user(user));
            case FloorEvent.PositionsBatch e ->
                e.positions().stream().anyMatch(p -> p.userId().equals(user(user)));
            case FloorEvent.PresenceJoined e -> e.presence().userId().equals(user(user));
            case FloorEvent.PresenceLeft e -> e.userId().equals(user(user));
            case FloorEvent.PresenceUpdated e -> e.userId().equals(user(user));
            case FloorEvent.SitState e -> e.userId().equals(user(user));
            case FloorEvent.SlotUpdated e -> false;
            case FloorEvent.StudioUpdated e -> false;
            case FloorEvent.StudioNeonChanged e -> false;
        };
    }

    private List<StudioSlot> slotUpdatesTo(String connection) {
        return eventsTo(connection, FloorEvent.SlotUpdated.class).stream()
                .map(FloorEvent.SlotUpdated::slot)
                .toList();
    }

    @Test
    void publicStudiosListCountsMembersIncludingDisconnectGraceAndPreservesAllocatedSlots() {
        load(publicStudio(2), studio("s1", 2, 1, user(9)), publicStudio(1));
        join(1, "a");
        join(2, "b");
        actor.tell(new WorldCommand.ListFloors(conn("b")));
        WorldReply.FloorList empty = (WorldReply.FloorList) lastReplyTo("b");
        assertThat(empty.publicStudios())
                .containsExactly(
                        new StudioSlot(StudioSlotState.OCCUPIED, "공개 작업실 1", 1, "public-1", 0),
                        new StudioSlot(StudioSlotState.OCCUPIED, "공개 작업실 2", 2, "public-2", 0));
        enter(1, "a", "public-2");
        enter(2, "b", "public-2");
        actor.tell(new WorldCommand.ListFloors(conn("b")));
        assertThat(((WorldReply.FloorList) lastReplyTo("b")).publicStudios())
                .extracting(StudioSlot::online)
                .containsExactly(0, 2);
        actor.tell(new WorldCommand.Disconnect(user(1), conn("a")));
        actor.tell(new WorldCommand.ListFloors(conn("b")));
        WorldReply.FloorList occupied = (WorldReply.FloorList) lastReplyTo("b");
        assertThat(occupied.publicStudios()).extracting(StudioSlot::online).containsExactly(0, 2);
        assertThat(occupied.floors().get(0).online()).isEqualTo(2);
        assertThat(occupied.floors().get(0).slots()).isEmpty();
        assertThat(occupied.floors().get(1).slots())
                .isEqualTo(empty.floors().get(1).slots());
    }

    // --- entering

    @Test
    void entering_moves_the_person_out_of_the_floor_and_into_the_room() {
        load(publicStudio(2));
        join(1, "a");
        join(2, "b");
        outbox.clear();

        enter(1, "a", "public-2");

        assertThat(floorEventsTo("b")).containsExactly(new FloorEvent.PresenceLeft(user(1), LeaveReason.FLOOR_CHANGED));
        WorldReply.StudioEntered reply = entered("a");
        assertThat(reply.studio().studioId()).isEqualTo("public-2");
        FloorSnapshot room = reply.snapshot();
        assertThat(room.floor().mapId()).isEqualTo("studio");
        assertThat(room.floor().id()).isEqualTo(FLOOR_1);
        assertThat(room.studio()).isEqualTo(reply.studio());
        assertThat(room.slots()).isEmpty();
        assertThat(room.presences()).extracting(Presence::userId).containsExactly(user(1));
        List<FloorBroadcast> inRoom = roomBroadcasts("public-2");
        assertThat(inRoom).hasSize(1);
        assertThat(inRoom.get(0).event()).isInstanceOf(FloorEvent.PresenceJoined.class);
        assertThat(inRoom.get(0).recipients()).containsExactly(conn("a"));
        assertThat(room.seq()).isEqualTo(inRoom.get(0).seq());
        assertThat(actor.roomMembership().roomOf(user(1))).contains(PUBLIC_2);
        assertThat(actor.roomMembership().roomOf(user(2))).isEmpty();
        assertThat(freshSnapshot(2, "b").presences())
                .extracting(Presence::userId)
                .containsExactly(user(2));
    }

    @Test
    void someone_seated_comes_into_the_room_standing() {
        load(publicStudio(2));
        join(1, "a");
        walk(1, "a", 48, 112);
        actor.tell(new WorldCommand.Sit(user(1), conn("a"), "stool-2"));

        enter(1, "a", "public-2");

        assertThat(presenceOf(entered("a").snapshot(), 1).seatId()).isNull();
    }

    @Test
    void the_door_must_be_in_reach_and_on_the_same_floor() {
        load(publicStudio(2), studio("s2", 2, 2, user(9)));
        join(1, "a");
        walk(1, "a", FAR.x(), FAR.y());

        enter(1, "a", "public-2");
        assertRejected("a", StudioEntryError.TOO_FAR_FROM_DOOR);

        walk(1, "a", 48, 48);
        enter(1, "a", "s2"); // floor 2's door, standing on floor 1 at the same spot
        assertRejected("a", StudioEntryError.TOO_FAR_FROM_DOOR);
        assertThat(actor.roomMembership().roomOf(user(1))).isEmpty();
    }

    @Test
    void an_unknown_studio_or_an_empty_slot_cannot_be_entered() {
        load(publicStudio(2));
        join(1, "a");

        enter(1, "a", "nope");
        assertRejected("a", StudioEntryError.UNKNOWN_STUDIO);
        enter(1, "a", "public-1"); // not in the directory: its door leads nowhere
        assertRejected("a", StudioEntryError.UNKNOWN_STUDIO);
    }

    @Test
    void entering_twice_or_leaving_from_outside_is_the_wrong_place() {
        load(publicStudio(2));
        join(1, "a");

        leave(1, "a");
        assertRejected("a", StudioEntryError.WRONG_PLACE);

        enter(1, "a", "public-2");
        enter(1, "a", "public-2");
        assertRejected("a", StudioEntryError.WRONG_PLACE);
    }

    @Test
    void a_command_from_a_stale_connection_is_not_joined() {
        load(publicStudio(2));
        join(1, "a");

        enter(1, "old", "public-2");

        assertThat(lastReplyTo("old")).isEqualTo(new WorldReply.Rejected(WorldErrorCode.NOT_JOINED));
    }

    @Test
    void intentionalExitResumesTheSameStudioSilently() {
        load(publicStudio(2));
        join(1, "a");
        join(2, "b");
        enter(1, "a", "public-2");
        enter(2, "b", "public-2");
        var before = entered("b").snapshot();
        outbox.clear();
        actor.tell(new WorldCommand.Disconnect(user(2), conn("b"), true));
        advance(Duration.ofSeconds(9));
        join(2, "b2");
        var resumed = entered("b2").snapshot();
        assertThat(resumed.studio()).isEqualTo(before.studio());
        assertThat(presenceOf(resumed, 2)).isEqualTo(presenceOf(before, 2));
        assertThat(actor.roomMembership().roomOf(user(2))).contains(PUBLIC_2);
        assertThat(eventsTo("a", FloorEvent.PresenceLeft.class)).isEmpty();
        assertThat(eventsTo("a", FloorEvent.PresenceJoined.class)).isEmpty();
        assertThat(eventsTo("a", FloorEvent.PresenceUpdated.class)).isEmpty();
    }

    @Test
    void intentionalExitFreesTheEighthStudioSlotAfterLeaveGrace() {
        load(publicStudio(2));
        for (int i = 1; i <= 8; i++) {
            join(i, "c" + i);
            enter(i, "c" + i, "public-2");
            entered("c" + i);
        }
        join(9, "c9");
        enter(9, "c9", "public-2");
        assertRejected("c9", StudioEntryError.STUDIO_FULL);
        outbox.clear();
        actor.tell(new WorldCommand.Disconnect(user(8), conn("c8"), true));
        advance(Duration.ofSeconds(9));
        assertThat(actor.roomMembership().roomOf(user(8))).contains(PUBLIC_2);
        enter(9, "c9", "public-2");
        assertRejected("c9", StudioEntryError.STUDIO_FULL);
        advance(Duration.ofSeconds(2));
        assertThat(eventsTo("c1", FloorEvent.PresenceUpdated.class)).isEmpty();
        assertThat(eventsTo("c1", FloorEvent.PresenceLeft.class))
                .containsExactly(new FloorEvent.PresenceLeft(user(8), LeaveReason.DISCONNECTED));
        assertThat(actor.roomMembership().roomOf(user(8))).isEmpty();
        enter(9, "c9", "public-2");
        assertThat(entered("c9").snapshot().presences()).hasSize(8);
    }

    // --- capacity (Review Focus 4)

    @Test
    void the_ninth_is_refused_counting_someone_in_the_grace_and_stays_on_the_floor() {
        load(publicStudio(2));
        for (int i = 1; i <= 8; i++) {
            join(i, "c" + i);
            enter(i, "c" + i, "public-2");
            entered("c" + i);
        }
        actor.tell(new WorldCommand.Disconnect(user(8), conn("c8")));
        connections.close(conn("c8"));
        advance(Duration.ofMinutes(9));
        assertThat(presenceOf(freshSnapshot(1, "c1"), 8).away()).isTrue();
        join(9, "c9");

        enter(9, "c9", "public-2");

        assertRejected("c9", StudioEntryError.STUDIO_FULL);
        assertThat(actor.roomMembership().roomOf(user(9))).isEmpty();
        assertThat(freshSnapshot(9, "c9").studio()).isNull();

        advance(settings.grace().plusSeconds(1)); // the grace ends: a place frees up
        enter(9, "c9", "public-2");
        assertThat(entered("c9").snapshot().presences()).hasSize(8);
    }

    @Test
    void connectedAwayKeepsRoomHearingAndExitsStillAwayWithScopedUpdates() {
        load(publicStudio(2));
        join(1, "a");
        join(2, "b");
        join(3, "corridor");
        enter(1, "a", "public-2");
        enter(2, "b", "public-2");
        cycleHearing();
        outbox.clear();
        actor.tell(new WorldCommand.SetAway(user(1), conn("a"), true));
        cycleHearing();
        assertThat(outbox.audibleSets()).isEmpty();
        assertThat(eventsTo("b", FloorEvent.PresenceUpdated.class)).hasSize(1);
        assertThat(eventsTo("corridor", FloorEvent.PresenceUpdated.class)).isEmpty();
        assertThat(actor.roomMembership().roomOf(user(1))).contains(PUBLIC_2);
        assertThat(presenceOf(freshSnapshot(2, "b"), 1).away()).isTrue();
        leave(1, "a");
        assertThat(presenceOf(exited("a").snapshot(), 1).away()).isTrue();
    }

    // --- scope (Review Focus 1)

    @Test
    void bubbles_emotes_and_positions_never_cross_the_room_boundary() {
        load(publicStudio(1), publicStudio(2));
        join(1, "a");
        enter(1, "a", "public-2"); // room A
        join(2, "b"); // corridor
        join(3, "c");
        walk(3, "c", 48, 48); // within reach of public-studio:1
        enter(3, "c", "public-1"); // room B
        entered("c");
        outbox.clear();

        actor.tell(new WorldCommand.SendChat(user(1), conn("a"), "안에서"));
        actor.tell(new WorldCommand.SendEmote(user(1), conn("a"), EmoteKind.HEART));
        walk(1, "a", 48, 112);
        actor.tell(new WorldCommand.SendChat(user(2), conn("b"), "밖에서"));
        actor.tell(new WorldCommand.SendEmote(user(2), conn("b"), EmoteKind.CLAP));
        walk(2, "b", 80, 112);
        actor.tell(new WorldCommand.SendChat(user(3), conn("c"), "옆방"));
        walk(3, "c", 80, 112);
        tick();

        assertThat(eventsTo("b")).noneMatch(e -> from(e, 1) || from(e, 3));
        assertThat(eventsTo("a")).noneMatch(e -> from(e, 2) || from(e, 3));
        assertThat(eventsTo("c")).noneMatch(e -> from(e, 1) || from(e, 2));
        // Each still sees its own scope.
        assertThat(eventsTo("a", FloorEvent.ChatBubble.class))
                .extracting(FloorEvent.ChatBubble::userId)
                .containsExactly(user(1));
        assertThat(eventsTo("b", FloorEvent.ChatBubble.class))
                .extracting(FloorEvent.ChatBubble::userId)
                .containsExactly(user(2));
        // R12: bubbles and emotes in a room take no room seq.
        assertThat(roomBroadcasts("public-2"))
                .filteredOn(
                        b -> b.event() instanceof FloorEvent.ChatBubble || b.event() instanceof FloorEvent.EmoteShown)
                .allSatisfy(b -> assertThat(b.seq()).isZero());
    }

    @Test
    void two_in_the_same_room_see_each_other_and_the_corridor_sees_neither() {
        load(publicStudio(2));
        join(1, "a");
        enter(1, "a", "public-2");
        join(2, "b");
        enter(2, "b", "public-2");

        assertThat(entered("b").snapshot().presences())
                .extracting(Presence::userId)
                .containsExactly(user(1), user(2));
        assertThat(roomEventsTo("a"))
                .contains(new FloorEvent.PresenceJoined(presenceOf(entered("b").snapshot(), 2)));
        join(3, "c");
        assertThat(freshSnapshot(3, "c").presences())
                .extracting(Presence::userId)
                .containsExactly(user(3));
    }

    @Test
    void a_reconnect_within_the_grace_lands_in_the_room_again() {
        load(publicStudio(2));
        join(1, "a");
        enter(1, "a", "public-2");
        join(2, "b");
        enter(2, "b", "public-2");
        actor.tell(new WorldCommand.Disconnect(user(1), conn("a")));
        outbox.clear();

        join(1, "a2");

        WorldReply.StudioEntered back = entered("a2");
        assertThat(back.studio().studioId()).isEqualTo("public-2");
        assertThat(back.snapshot().presences()).extracting(Presence::userId).contains(user(1), user(2));
        assertThat(eventsTo("b"))
                .noneMatch(e -> e instanceof FloorEvent.PresenceJoined || e instanceof FloorEvent.PresenceLeft);

        // A snapshot request in the room answers with the room (room scope).
        assertThat(freshSnapshot(1, "a2").studio()).isEqualTo(back.studio());
    }

    @Test
    void an_expired_grace_in_a_room_leaves_the_room() {
        load(publicStudio(2));
        join(1, "a");
        enter(1, "a", "public-2");
        join(2, "b");
        enter(2, "b", "public-2");
        actor.tell(new WorldCommand.Disconnect(user(1), conn("a")));
        connections.close(conn("a"));
        outbox.clear();

        advance(settings.grace().plusSeconds(1));

        assertThat(roomEventsTo("b")).contains(new FloorEvent.PresenceLeft(user(1), LeaveReason.DISCONNECTED));
        assertThat(actor.roomMembership().roomOf(user(1))).isEmpty();
    }

    // --- lock (Review Focus 2)

    @Test
    void a_locked_studio_lets_the_owner_in_and_checks_everyone_else() {
        StudioEntry s2 = locked(studio("s2", 2, 2, user(1)), 3);
        load(s2);
        join(1, "owner");
        ride(1, "owner", FLOOR_2);
        join(2, "guest");
        ride(2, "guest", FLOOR_2);

        enter(2, "guest", "s2", EntryGrant.NONE);
        assertRejected("guest", StudioEntryError.PASSWORD_REQUIRED);
        enter(2, "guest", "s2", EntryGrant.PASSWORD_WRONG);
        assertRejected("guest", StudioEntryError.WRONG_PASSWORD);
        enter(2, "guest", "s2", EntryGrant.RATE_LIMITED);
        assertRejected("guest", StudioEntryError.TOO_MANY_ATTEMPTS);
        enter(2, "guest", "s2", new EntryGrant.PasswordOk(2)); // checked against the lock before the last change
        assertRejected("guest", StudioEntryError.PASSWORD_REQUIRED);
        assertThat(actor.roomMembership().roomOf(user(2))).isEmpty();

        enter(1, "owner", "s2", EntryGrant.NONE);
        entered("owner");
        enter(2, "guest", "s2", new EntryGrant.PasswordOk(3));
        entered("guest");
    }

    @Test
    void a_password_checked_before_the_password_changed_no_longer_opens_the_door() {
        StudioEntry s2 = locked(studio("s2", 2, 2, user(1)), 3);
        load(s2);
        join(2, "guest");
        ride(2, "guest", FLOOR_2);
        actor.tell(new WorldCommand.StudioChanged(locked(studio("s2", 2, 2, user(1)), 4))); // new password

        enter(2, "guest", "s2", new EntryGrant.PasswordOk(3));

        assertRejected("guest", StudioEntryError.PASSWORD_REQUIRED);
    }

    @Test
    void locking_keeps_those_inside_and_tells_them() {
        load(studio("s2", 2, 2, user(1)));
        join(2, "guest");
        ride(2, "guest", FLOOR_2);
        enter(2, "guest", "s2");
        entered("guest");
        outbox.clear();

        actor.tell(new WorldCommand.StudioChanged(locked(studio("s2", 2, 2, user(1)), 1)));

        assertThat(actor.roomMembership().roomOf(user(2))).contains(new RoomId("s2"));
        List<FloorEvent.StudioUpdated> updates = eventsTo("guest", FloorEvent.StudioUpdated.class);
        assertThat(updates).hasSize(1);
        assertThat(updates.get(0).studio().locked()).isTrue();
        assertThat(roomBroadcasts("s2")).extracting(FloorBroadcast::event).containsExactly(updates.get(0));
    }

    // --- leaving

    @Test
    void leaving_needs_the_exit_and_puts_you_on_the_door_cell_facing_down() {
        load(publicStudio(2));
        join(1, "a");
        enter(1, "a", "public-2");
        join(2, "b");
        enter(2, "b", "public-2");
        join(3, "c");
        walk(1, "a", FAR.x(), FAR.y());

        leave(1, "a");
        assertRejected("a", StudioEntryError.TOO_FAR_FROM_DOOR);

        walk(1, "a", 48, 48);
        outbox.clear();
        leave(1, "a");

        WorldReply.StudioExited out = exited("a");
        assertThat(out.studioId()).isEqualTo("public-2");
        assertThat(out.reason()).isEqualTo(StudioExitReason.LEFT);
        assertThat(out.snapshot().floor().id()).isEqualTo(FLOOR_1);
        assertThat(out.snapshot().studio()).isNull();
        Presence me = presenceOf(out.snapshot(), 1);
        assertThat(me.position()).isEqualTo(doorCell(2));
        assertThat(me.facing()).isEqualTo(Facing.DOWN);
        assertThat(roomEventsTo("b")).containsExactly(new FloorEvent.PresenceLeft(user(1), LeaveReason.FLOOR_CHANGED));
        assertThat(floorEventsTo("c")).containsExactly(new FloorEvent.PresenceJoined(me));
        assertThat(actor.roomMembership().roomOf(user(1))).isEmpty();
    }

    @Test
    void the_room_seq_keeps_growing_after_the_room_empties() {
        load(publicStudio(2));
        join(1, "a");
        enter(1, "a", "public-2");
        long first = entered("a").snapshot().seq();
        leave(1, "a");

        enter(1, "a", "public-2");

        long again = entered("a").snapshot().seq();
        assertThat(again).isGreaterThan(first + 1); // the leave took a seq too
        List<Long> seqs = roomBroadcasts("public-2").stream()
                .map(FloorBroadcast::seq)
                .filter(s -> s > 0)
                .toList();
        assertThat(seqs).isSorted().doesNotHaveDuplicates();
        assertThat(seqs.get(seqs.size() - 1)).isEqualTo(again);
    }

    @Test
    void the_elevator_cannot_be_used_from_inside() {
        load(publicStudio(2));
        join(1, "a");
        enter(1, "a", "public-2");

        actor.tell(new WorldCommand.UseElevator(user(1), conn("a"), FLOOR_2));

        assertRejected("a", WorldErrorCode.NOT_AT_ELEVATOR);
    }

    @Test
    void the_booth_is_closed_to_walking() {
        load(publicStudio(2));
        join(1, "a");
        enter(1, "a", "public-2");
        walk(1, "a", 144, 112);

        long seq = move(1, "a", 176, 112);

        assertThat(lastReplyTo("a"))
                .isEqualTo(new WorldReply.PositionCorrection(new WorldPoint(144, 112), Facing.RIGHT, seq));
    }

    // --- closing (Review Focus 5)

    @Test
    void closing_moves_everyone_inside_to_the_door_and_empties_the_slot() {
        load(studio("s2", 2, 2, user(1)));
        join(1, "a");
        ride(1, "a", FLOOR_2);
        join(2, "b");
        ride(2, "b", FLOOR_2);
        join(3, "c");
        ride(3, "c", FLOOR_2);
        enter(1, "a", "s2");
        enter(2, "b", "s2");
        actor.tell(new WorldCommand.Disconnect(user(2), conn("b"))); // in the grace: moved out too, no reply
        outbox.clear();

        actor.tell(new WorldCommand.StudioClosed("s2"));

        WorldReply.StudioExited out = exited("a");
        assertThat(out.reason()).isEqualTo(StudioExitReason.CLOSED);
        FloorSnapshot corridor = freshSnapshot(3, "c");
        assertThat(corridor.presences()).extracting(Presence::userId).contains(user(1), user(2), user(3));
        assertThat(presenceOf(corridor, 1).position()).isEqualTo(doorCell(2));
        assertThat(presenceOf(corridor, 2).position()).isEqualTo(doorCell(2));
        assertThat(actor.roomMembership().roomOf(user(1))).isEmpty();
        assertThat(actor.roomMembership().roomOf(user(2))).isEmpty();
        assertThat(slotUpdatesTo("c")).last().isEqualTo(StudioSlot.empty(2));
        assertThat(out.snapshot().slots()).contains(StudioSlot.empty(2));

        // The next allocation of the slot is a new studio: open, a new room.
        actor.tell(new WorldCommand.StudioChanged(studio("s2-next", 2, 2, user(3))));
        enter(3, "c", "s2");
        assertRejected("c", StudioEntryError.UNKNOWN_STUDIO);
        enter(3, "c", "s2-next");
        assertThat(entered("c").snapshot().presences())
                .extracting(Presence::userId)
                .containsExactly(user(3));
    }

    @Test
    void a_reload_closes_studios_that_are_gone_and_a_new_studio_takes_over_a_stale_slot() {
        load(studio("s2", 2, 2, user(1)), publicStudio(2));
        join(1, "a");
        enter(1, "a", "public-2");

        load(studio("s2", 2, 2, user(1))); // public-2 vanished
        assertThat(exited("a").reason()).isEqualTo(StudioExitReason.CLOSED);

        join(2, "b");
        ride(2, "b", FLOOR_2);
        enter(2, "b", "s2");
        actor.tell(new WorldCommand.StudioChanged(studio("other", 2, 2, user(5)))); // s2's close was missed
        assertThat(exited("b").reason()).isEqualTo(StudioExitReason.CLOSED);
        enter(2, "b", "s2");
        assertRejected("b", StudioEntryError.UNKNOWN_STUDIO);
    }

    // --- floors, slots, elevator list

    @Test
    void slots_show_state_name_and_head_count_on_the_floor() {
        load(studio("s1", 2, 1, user(1)), locked(studio("s3", 2, 3, user(3)), 1));
        join(1, "a");
        ride(1, "a", FLOOR_2);
        join(2, "b");
        ride(2, "b", FLOOR_2);
        FloorSnapshot floor = snapshotOf("b");
        assertThat(floor.slots())
                .containsExactly(
                        new StudioSlot(StudioSlotState.OCCUPIED, "studio s1", 1, "s1", 0),
                        StudioSlot.empty(2),
                        new StudioSlot(StudioSlotState.LOCKED, "studio s3", 3, "s3", 0),
                        StudioSlot.empty(4));
        walk(1, "a", 48, 48);
        outbox.clear();

        enter(1, "a", "s1");

        assertThat(slotUpdatesTo("b"))
                .containsExactly(new StudioSlot(StudioSlotState.OCCUPIED, "studio s1", 1, "s1", 1));
        actor.tell(new WorldCommand.ListFloors(conn("b")));
        WorldReply.FloorList list = (WorldReply.FloorList) lastReplyTo("b");
        FloorSummary two = list.floors().get(1);
        assertThat(two.online()).isEqualTo(2); // the corridor and the room
        assertThat(two.slots().get(0).online()).isEqualTo(1);
        assertThat(list.floors().get(0).slots()).isEmpty();
    }

    @Test
    void the_hall_counts_its_public_studios() {
        load(publicStudio(2));
        join(1, "a");
        join(2, "b");
        enter(1, "a", "public-2");

        actor.tell(new WorldCommand.ListFloors(conn("b")));

        assertThat(((WorldReply.FloorList) lastReplyTo("b")).floors().get(0).online())
                .isEqualTo(2);
    }

    @Test
    void an_added_floor_is_listed_and_reachable_by_elevator() {
        join(1, "a");

        actor.tell(new WorldCommand.FloorAdded(new FloorId("3")));
        actor.tell(new WorldCommand.ListFloors(conn("a")));

        WorldReply.FloorList list = (WorldReply.FloorList) lastReplyTo("a");
        assertThat(list.floors()).extracting(f -> f.floor().number()).containsExactly(1, 2, 3);
        assertThat(list.floors().get(2).floor().mapId()).isEqualTo("floor-template");
        assertThat(list.floors().get(2).slots())
                .containsExactly(StudioSlot.empty(1), StudioSlot.empty(2), StudioSlot.empty(3), StudioSlot.empty(4));
        ride(1, "a", new FloorId("3"));
        assertThat(snapshotOf("a").floor().id()).isEqualTo(new FloorId("3"));
    }

    @Test
    void a_studio_on_a_floor_not_yet_known_brings_the_floor() {
        join(1, "a");

        actor.tell(new WorldCommand.StudioChanged(studio("s5", 3, 1, user(2))));
        actor.tell(new WorldCommand.ListFloors(conn("a")));

        WorldReply.FloorList list = (WorldReply.FloorList) lastReplyTo("a");
        assertThat(list.floors()).extracting(f -> f.floor().number()).containsExactly(1, 2, 3);
        assertThat(list.floors().get(2).slots().get(0).studioId()).isEqualTo("s5");
    }

    @Test
    void the_floors_changed_hint_goes_out_at_most_once_a_second() {
        join(1, "a");
        advance(Duration.ofSeconds(2));
        long before = hints("a");

        actor.tell(new WorldCommand.FloorAdded(new FloorId("3")));
        actor.tell(new WorldCommand.FloorAdded(new FloorId("4")));
        join(2, "b");
        tick();
        assertThat(hints("a")).isEqualTo(before + 1);

        actor.tell(new WorldCommand.FloorAdded(new FloorId("5")));
        for (int i = 0; i < 10; i++) {
            tick(); // 0.5 s
        }
        assertThat(hints("a")).isEqualTo(before + 1);
        advance(Duration.ofMillis(600));
        assertThat(hints("a")).isEqualTo(before + 2);
        advance(Duration.ofSeconds(3)); // nothing changed since
        assertThat(hints("a")).isEqualTo(before + 2);
    }

    private long hints(String connection) {
        return repliesTo(connection).stream()
                .filter(WorldReply.FloorsChanged.class::isInstance)
                .count();
    }

    // --- hearing (Ruling R17)

    @Test
    void the_same_room_hears_at_any_distance_and_the_corridor_never_hears_inside() {
        load(publicStudio(2));
        join(1, "a");
        enter(1, "a", "public-2");
        join(2, "b");
        enter(2, "b", "public-2");
        walk(2, "b", 288, 16); // the far corner, beyond the hallway range
        join(3, "c"); // right outside the door
        cycleHearing();

        assertThat(latestAudible(1)).isEqualTo(Set.of(user(2)));
        assertThat(latestAudible(2)).isEqualTo(Set.of(user(1)));
        assertThat(latestAudible(3)).isEmpty();
        assertThat(lastSet(1).sameRoom()).isEqualTo(Set.of(user(2)));

        leave(1, "a"); // back in the corridor next to 3
        cycleHearing();
        assertThat(latestAudible(1)).isEqualTo(Set.of(user(3)));
        assertThat(latestAudible(3)).isEqualTo(Set.of(user(1)));
        assertThat(latestAudible(2)).isEmpty();
    }

    @Test
    void a_close_drops_the_room_hearing_and_the_corridor_rule_takes_over_at_the_door() {
        // Final review M12 (S4 N1): voice inside a room depends on the room's hearing, so a close must end it.
        load(studio("s2", 2, 2, user(1)));
        join(1, "a");
        ride(1, "a", FLOOR_2);
        join(2, "b");
        ride(2, "b", FLOOR_2);
        join(3, "c");
        ride(3, "c", FLOOR_2); // stays in the corridor, within reach of door 2
        enter(1, "a", "s2");
        enter(2, "b", "s2");
        cycleHearing();
        assertThat(latestAudible(1)).isEqualTo(Set.of(user(2)));
        assertThat(lastSet(1).sameRoom()).isEqualTo(Set.of(user(2)));
        assertThat(latestAudible(3)).isEmpty();

        actor.tell(new WorldCommand.StudioClosed("s2"));
        cycleHearing();

        // Everyone stands on the door cell next to 3: the corridor's distance rule, no "same room" any more.
        assertThat(latestAudible(1)).isEqualTo(Set.of(user(2), user(3)));
        assertThat(latestAudible(2)).isEqualTo(Set.of(user(1), user(3)));
        assertThat(latestAudible(3)).isEqualTo(Set.of(user(1), user(2)));
        assertThat(lastSet(1).sameRoom()).isEmpty();
        assertThat(lastSet(3).sameRoom()).isEmpty();
    }

    @Test
    void someone_in_the_grace_inside_a_room_is_heard_by_nobody_until_they_reconnect() {
        // Final review M12 (S4 N1): a closed socket leaves every pair at once (R19), in a room too.
        load(publicStudio(2));
        join(1, "a");
        enter(1, "a", "public-2");
        join(2, "b");
        enter(2, "b", "public-2");
        cycleHearing();
        assertThat(latestAudible(1)).isEqualTo(Set.of(user(2)));

        actor.tell(new WorldCommand.Disconnect(user(2), conn("b")));
        cycleHearing();
        assertThat(latestAudible(1)).isEmpty();
        assertThat(actor.roomMembership().roomOf(user(2))).contains(PUBLIC_2); // still counted inside

        join(2, "b2"); // back within the grace: in the room again, heard again
        cycleHearing();
        assertThat(latestAudible(1)).isEqualTo(Set.of(user(2)));
        assertThat(latestAudible(2)).isEqualTo(Set.of(user(1)));
        assertThat(lastSet(2).sameRoom()).isEqualTo(Set.of(user(1)));
    }

    private void cycleHearing() {
        advance(settings.tickPeriod().multipliedBy(settings.audibleEveryTicks()));
    }

    private com.jeeklee.loft.world.application.port.AudibleSet lastSet(int user) {
        List<com.jeeklee.loft.world.application.port.AudibleSet> sets = outbox.audibleSetsOf(user(user));
        assertThat(sets).as("audible sets of %d", user).isNotEmpty();
        return sets.get(sets.size() - 1);
    }

    private Set<ParticipantId> latestAudible(int user) {
        return lastSet(user).audible();
    }

    @Test
    void membership_is_readable_from_another_thread_as_a_published_copy() {
        load(publicStudio(2));
        join(1, "a");
        enter(1, "a", "public-2");

        Optional<RoomId> seen = java.util.concurrent.CompletableFuture.supplyAsync(
                        () -> actor.roomMembership().roomOf(user(1)))
                .join();

        assertThat(seen).contains(PUBLIC_2);
    }

    @Test
    void membership_is_published_even_when_the_command_fails_after_moving_someone() {
        WorldActor failing = new WorldActor(
                settings,
                com.jeeklee.loft.world.application.support.WorldFixtures.maps(),
                new com.jeeklee.loft.world.application.port.WorldOutbox() {
                    @Override
                    public void reply(com.jeeklee.loft.world.domain.model.presence.ConnectionId to, WorldReply reply) {
                        if (reply instanceof WorldReply.StudioEntered) {
                            throw new IllegalStateException("outbox broke");
                        }
                    }

                    @Override
                    public void broadcast(FloorBroadcast broadcast) {}

                    @Override
                    public void audibleSet(com.jeeklee.loft.world.application.port.AudibleSet update) {}

                    @Override
                    public void performState(com.jeeklee.loft.world.application.port.PerformState state) {}

                    @Override
                    public void stageChanged(com.jeeklee.loft.world.application.port.StageChange change) {}
                },
                connections,
                scheduler,
                clock,
                Runnable::run);
        failing.tell(new WorldCommand.LoadDirectory(List.of(publicStudio(2)), List.of(FLOOR_2)));
        failing.tell(new WorldCommand.Join(
                user(1), com.jeeklee.loft.world.application.support.WorldFixtures.profile("u1"), conn("a")));

        failing.tell(new WorldCommand.EnterStudio(user(1), conn("a"), "public-2", EntryGrant.NONE));

        assertThat(failing.roomMembership().roomOf(user(1))).contains(PUBLIC_2);
    }

    @Test
    void a_studio_that_closes_and_comes_back_keeps_counting_its_room_seq() {
        load(publicStudio(2));
        join(1, "a");
        enter(1, "a", "public-2");
        long before = entered("a").snapshot().seq();
        load(); // public-2 vanished from a reload: closed, everyone out
        assertThat(exited("a").reason()).isEqualTo(StudioExitReason.CLOSED);

        load(publicStudio(2)); // and came back (Ruling R25)
        enter(1, "a", "public-2");

        assertThat(entered("a").snapshot().seq()).isGreaterThan(before + 1);
    }

    @Test
    void room_broadcasts_count_in_the_room_scope_not_the_floor_scope() {
        load(publicStudio(2));
        join(1, "a");

        enter(1, "a", "public-2");

        assertThat(roomBroadcasts("public-2")).allSatisfy(b -> {
            assertThat(b.floor()).isEqualTo(FLOOR_1);
            assertThat(b.scopeKey()).isEqualTo("studio:public-2");
        });
        assertThat(outbox.broadcasts().stream().filter(b -> b.room() == null))
                .allSatisfy(b -> assertThat(b.scopeKey()).startsWith("floor:"));
    }
}
