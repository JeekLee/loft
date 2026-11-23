package com.jeeklee.loft.world.application.actor;

import com.jeeklee.loft.world.domain.model.presence.LeaveReason;
import com.jeeklee.loft.world.domain.model.presence.Presence;
import com.jeeklee.loft.world.domain.model.studio.StudioEntry;

import static com.jeeklee.loft.world.application.support.WorldFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.world.application.command.EntryGrant;
import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.application.port.RoomId;
import com.jeeklee.loft.world.domain.event.FloorEvent;
import com.jeeklee.loft.world.domain.event.WorldReply;
import com.jeeklee.loft.world.domain.exception.StudioEntryError;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

class WorldActorVisitTest extends WorldActorTestBase {
    private void load(StudioEntry... entries) {
        actor.tell(new WorldCommand.LoadDirectory(List.of(entries), List.of(FLOOR_2)));
    }

    private void visit(int n, String c, String studio, EntryGrant grant) {
        actor.tell(new WorldCommand.VisitStudio(user(n), conn(c), studio, grant));
    }

    private void entered(String c, String studio) {
        assertThat(lastReplyTo(c)).isInstanceOf(WorldReply.StudioEntered.class);
        assertThat(snapshotOf(c).studio().studioId()).isEqualTo(studio);
    }

    @Test
    void visits_from_another_floor_without_door_reach_and_clears_floor_hearing() {
        load(studio("target", 2, 1, user(9)));
        join(1, "a");
        join(2, "b");
        advance(Duration.ofMillis(200));
        outbox.clear();
        visit(1, "a", "target", EntryGrant.NONE);
        entered("a", "target");
        assertThat(snapshotOf("a").floor().id()).isEqualTo(FLOOR_2);
        assertThat(eventsTo("b")).contains(new FloorEvent.PresenceLeft(user(1), LeaveReason.FLOOR_CHANGED));
        advance(Duration.ofMillis(200));
        assertThat(outbox.audibleSetsOf(user(2)).getLast().audible()).isEmpty();
        assertThat(outbox.audibleSetsOf(user(1)).getLast().audible()).isEmpty();
    }

    @Test
    void visits_from_room_to_room_without_an_intermediate_floor_baseline_and_closes_empty_room() {
        load(publicStudio(2), studio("target", 2, 1, user(9)));
        join(1, "a");
        visit(1, "a", "public-2", EntryGrant.NONE);
        long seq = snapshotOf("a").seq();
        outbox.clear();
        visit(1, "a", "target", EntryGrant.NONE);
        entered("a", "target");
        assertThat(repliesTo("a"))
                .noneMatch(r -> r instanceof WorldReply.StudioExited || r instanceof WorldReply.FloorChanged);
        assertThat(actor.roomMembership().roomOf(user(1))).contains(new RoomId("target"));
        join(2, "b");
        visit(2, "b", "public-2", EntryGrant.NONE);
        assertThat(snapshotOf("b").presences()).extracting(Presence::userId).containsExactly(user(2));
        assertThat(snapshotOf("b").seq()).isGreaterThan(seq + 1);
    }

    @Test
    void already_inside_returns_studio_entered_without_moving_even_when_full_or_newly_locked() {
        load(studio("target", 2, 1, user(9)));
        for (int i = 1; i <= 8; i++) {
            join(i, "c" + i);
            visit(i, "c" + i, "target", EntryGrant.NONE);
        }
        actor.tell(new WorldCommand.StudioChanged(locked(studio("target", 2, 1, user(9)), 4)));
        var before = freshSnapshot(1, "c1");
        outbox.clear();
        visit(1, "c1", "target", EntryGrant.NONE);
        entered("c1", "target");
        assertThat(snapshotOf("c1")).isEqualTo(before);
        assertThat(outbox.broadcasts()).isEmpty();
    }

    @Test
    void admission_refusals_keep_the_member_in_the_old_room() {
        load(publicStudio(2), locked(studio("target", 2, 1, user(9)), 4));
        join(1, "a");
        visit(1, "a", "public-2", EntryGrant.NONE);
        var before = freshSnapshot(1, "a");
        EntryGrant[] grants = {
            EntryGrant.NONE,
            new EntryGrant.PasswordOk(3),
            EntryGrant.PASSWORD_WRONG,
            EntryGrant.RATE_LIMITED,
            new EntryGrant.Banned(10)
        };
        StudioEntryError[] errors = {
            StudioEntryError.PASSWORD_REQUIRED,
            StudioEntryError.PASSWORD_REQUIRED,
            StudioEntryError.WRONG_PASSWORD,
            StudioEntryError.TOO_MANY_ATTEMPTS,
            StudioEntryError.ENTRY_BANNED
        };
        for (int i = 0; i < grants.length; i++) {
            outbox.clear();
            visit(1, "a", "target", grants[i]);
            assertThat(lastReplyTo("a")).isEqualTo(new WorldReply.Rejected(errors[i], i == 4 ? 10 : 0));
            assertThat(outbox.broadcasts()).isEmpty();
            assertThat(freshSnapshot(1, "a")).isEqualTo(before);
        }
        visit(1, "a", "missing", EntryGrant.NONE);
        assertThat(lastReplyTo("a")).isEqualTo(new WorldReply.Rejected(StudioEntryError.UNKNOWN_STUDIO));
        assertThat(freshSnapshot(1, "a")).isEqualTo(before);
    }

    @Test
    void full_room_counts_disconnected_members_and_does_not_move_the_visitor() {
        load(publicStudio(2), studio("target", 2, 1, user(99)));
        for (int i = 1; i <= 8; i++) {
            join(i, "c" + i);
            visit(i, "c" + i, "target", EntryGrant.NONE);
        }
        actor.tell(new WorldCommand.Disconnect(user(8), conn("c8")));
        join(9, "visitor");
        visit(9, "visitor", "public-2", EntryGrant.NONE);
        var before = freshSnapshot(9, "visitor");
        visit(9, "visitor", "target", EntryGrant.NONE);
        assertThat(lastReplyTo("visitor")).isEqualTo(new WorldReply.Rejected(StudioEntryError.STUDIO_FULL));
        assertThat(freshSnapshot(9, "visitor")).isEqualTo(before);
    }

    @Test
    void current_password_regular_and_owner_grants_enter_a_locked_studio() {
        load(locked(studio("target", 2, 1, user(3)), 4));
        for (int i = 1; i <= 3; i++) join(i, "c" + i);
        visit(1, "c1", "target", new EntryGrant.PasswordOk(4));
        visit(2, "c2", "target", new EntryGrant.Privileged());
        visit(3, "c3", "target", new EntryGrant.Privileged());
        for (int i = 1; i <= 3; i++) entered("c" + i, "target");
    }

    @Test
    void owner_visit_keeps_capacity_and_ban_checks_and_same_room_is_a_noop() {
        load(locked(studio("own", 2, 1, user(9)), 4));
        for (int i = 1; i <= 8; i++) {
            join(i, "c" + i);
            visit(i, "c" + i, "own", new EntryGrant.PasswordOk(4));
        }
        join(9, "owner");
        visit(9, "owner", "own", new EntryGrant.Privileged());
        assertThat(lastReplyTo("owner")).isEqualTo(new WorldReply.Rejected(StudioEntryError.STUDIO_FULL));
        actor.tell(new WorldCommand.Leave(user(8)));
        visit(9, "owner", "own", new EntryGrant.Banned(10));
        assertThat(lastReplyTo("owner")).isEqualTo(new WorldReply.Rejected(StudioEntryError.ENTRY_BANNED, 10));
        visit(9, "owner", "own", new EntryGrant.Privileged());
        entered("owner", "own");
        var before = freshSnapshot(9, "owner");
        outbox.clear();
        visit(9, "owner", "own", new EntryGrant.Privileged());
        assertThat(snapshotOf("owner")).isEqualTo(before);
        assertThat(repliesTo("owner")).hasSize(1);
        assertThat(outbox.broadcasts()).isEmpty();
    }
}
