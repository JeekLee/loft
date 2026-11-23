package com.jeeklee.loft.playback.domain.service;

import static com.jeeklee.loft.playback.domain.PlaybackAssertions.assertFails;
import static com.jeeklee.loft.playback.domain.model.Items.ALICE;
import static com.jeeklee.loft.playback.domain.model.Items.BOB;
import static com.jeeklee.loft.playback.domain.model.Items.CAROL;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.playback.domain.model.Items;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.channel.QueueItem;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import com.jeeklee.loft.playback.domain.model.common.StudioKindView;
import com.jeeklee.loft.playback.domain.service.PlaybackPermissions.Action;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The permission table (M5 plan P4): public/allocated × adder/other/admin/owner × inside/outside ×
 * remove/move/skip, and the delay. ALICE added the item; BOB is someone else; CAROL owns the allocated studio.
 */
class PlaybackPermissionsTest {

    private final QueueItem alicesItem = Items.song(ChannelId.studio("public-1"), 1, 5_000, ALICE);

    @ParameterizedTest(name = "{0} {1} {2} inside={3} -> {4}")
    @CsvSource({
        // kind, who, action, inside, expected (OK | PLY-005 | PLY-006)
        "PUBLIC, adder, REMOVE, true, OK",
        "PUBLIC, adder, REMOVE, false, OK",
        "PUBLIC, adder, SKIP, true, OK",
        "PUBLIC, adder, SKIP, false, OK",
        "PUBLIC, adder, MOVE, true, OK",
        "PUBLIC, adder, MOVE, false, PLY-005",
        "PUBLIC, other, REMOVE, true, PLY-006",
        "PUBLIC, other, REMOVE, false, PLY-005",
        "PUBLIC, other, SKIP, true, PLY-006",
        "PUBLIC, other, SKIP, false, PLY-005",
        "PUBLIC, other, MOVE, true, PLY-006",
        "PUBLIC, other, MOVE, false, PLY-005",
        "PUBLIC, admin, REMOVE, true, OK",
        "PUBLIC, admin, REMOVE, false, OK",
        "PUBLIC, admin, SKIP, true, OK",
        "PUBLIC, admin, SKIP, false, OK",
        "PUBLIC, admin, MOVE, true, OK",
        "PUBLIC, admin, MOVE, false, OK",
        "ALLOCATED, adder, REMOVE, true, OK",
        "ALLOCATED, adder, REMOVE, false, OK",
        "ALLOCATED, adder, SKIP, true, OK",
        "ALLOCATED, adder, SKIP, false, OK",
        "ALLOCATED, adder, MOVE, true, OK",
        "ALLOCATED, adder, MOVE, false, PLY-005",
        "ALLOCATED, other, REMOVE, true, OK",
        "ALLOCATED, other, REMOVE, false, PLY-005",
        "ALLOCATED, other, SKIP, true, OK",
        "ALLOCATED, other, SKIP, false, PLY-005",
        "ALLOCATED, other, MOVE, true, OK",
        "ALLOCATED, other, MOVE, false, PLY-005",
        "ALLOCATED, owner, REMOVE, true, OK",
        "ALLOCATED, owner, REMOVE, false, PLY-005",
        "ALLOCATED, owner, SKIP, false, PLY-005",
        "ALLOCATED, owner, MOVE, true, OK",
        "ALLOCATED, admin, REMOVE, true, OK",
        "ALLOCATED, admin, REMOVE, false, PLY-005",
        "ALLOCATED, admin, SKIP, false, PLY-005",
        "ALLOCATED, admin, MOVE, false, PLY-005",
    })
    void modify(StudioKindView kind, String who, Action action, boolean inside, String expected) {
        MemberId actor = actor(who);
        boolean admin = who.equals("admin");

        assertThat(PlaybackPermissions.canModify(action, kind, actor, alicesItem, inside, admin))
                .isEqualTo(expected.equals("OK"));
        if (expected.equals("OK")) {
            assertThatCode(() -> PlaybackPermissions.checkModify(action, kind, actor, alicesItem, inside, admin))
                    .doesNotThrowAnyException();
        } else {
            assertFails(
                    expected.equals("PLY-005") ? PlaybackErrorCode.NOT_INSIDE : PlaybackErrorCode.NOT_ALLOWED,
                    () -> PlaybackPermissions.checkModify(action, kind, actor, alicesItem, inside, admin));
        }
    }

    @ParameterizedTest(name = "delay {0} {1} -> {2}")
    @CsvSource({
        "PUBLIC, admin, OK",
        "PUBLIC, adder, PLY-006",
        "PUBLIC, other, PLY-006",
        "ALLOCATED, owner, OK",
        "ALLOCATED, admin, PLY-006",
        "ALLOCATED, other, PLY-006",
    })
    void delay(StudioKindView kind, String who, String expected) {
        MemberId actor = actor(who);
        @Nullable MemberId owner = kind == StudioKindView.ALLOCATED ? CAROL : null;
        boolean admin = who.equals("admin");

        if (expected.equals("OK")) {
            assertThatCode(() -> PlaybackPermissions.checkDelay(kind, actor, owner, admin))
                    .doesNotThrowAnyException();
        } else {
            assertFails(PlaybackErrorCode.NOT_ALLOWED, () -> PlaybackPermissions.checkDelay(kind, actor, owner, admin));
        }
    }

    @Test
    void addingNeedsTheActorInside() {
        assertThatCode(() -> PlaybackPermissions.checkAdd(true)).doesNotThrowAnyException();
        assertFails(PlaybackErrorCode.NOT_INSIDE, () -> PlaybackPermissions.checkAdd(false));
    }

    @Test
    void policyTable() {
        for (var policy : com.jeeklee.loft.playback.domain.model.channel.QueuePolicy.values()) {
            for (var kind : StudioKindView.values()) {
                for (boolean own : new boolean[] {false, true}) {
                    for (boolean inside : new boolean[] {false, true}) {
                        for (String role : new String[] {"owner", "regular", "other", "admin"}) {
                            for (Action action : Action.values()) {
                                MemberId member = own ? ALICE : BOB;
                                boolean privileged = role.equals("owner") || role.equals("regular");
                                boolean admin = role.equals("admin");
                                boolean exempt = own && action != Action.MOVE || admin && kind == StudioKindView.PUBLIC;
                                boolean allowed = exempt
                                        || inside
                                                && (kind == StudioKindView.PUBLIC
                                                        ? own
                                                        : policy
                                                                        == com.jeeklee.loft.playback.domain.model
                                                                                .channel.QueuePolicy.ANYONE
                                                                || privileged);
                                assertThat(PlaybackPermissions.canModify(
                                                action, kind, member, alicesItem, inside, admin, policy, privileged))
                                        .as("%s %s own=%s inside=%s %s %s", policy, kind, own, inside, role, action)
                                        .isEqualTo(allowed);
                                if (allowed) {
                                    assertThatCode(() -> PlaybackPermissions.checkModify(
                                                    action,
                                                    kind,
                                                    member,
                                                    alicesItem,
                                                    inside,
                                                    admin,
                                                    policy,
                                                    privileged))
                                            .doesNotThrowAnyException();
                                } else {
                                    assertFails(
                                            inside ? PlaybackErrorCode.NOT_ALLOWED : PlaybackErrorCode.NOT_INSIDE,
                                            () -> PlaybackPermissions.checkModify(
                                                    action,
                                                    kind,
                                                    member,
                                                    alicesItem,
                                                    inside,
                                                    admin,
                                                    policy,
                                                    privileged));
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private static MemberId actor(String who) {
        return switch (who) {
            case "adder" -> ALICE;
            case "owner" -> CAROL;
            case "admin" -> new MemberId("00000000-0000-7000-8000-0000000000ad");
            default -> BOB;
        };
    }
}
