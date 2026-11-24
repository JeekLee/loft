package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.protocol.v1.EnterStudio;
import com.jeeklee.loft.world.application.dto.EntryGrant;
import com.jeeklee.loft.world.application.dto.WorldCommand;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.presence.ConnectionId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import org.junit.jupiter.api.Test;

/**
 * EnterStudio (M4 S5, Ruling R4): a password is checked off the actor on a bounded executor and only its result
 * ({@link EntryGrant}) reaches the actor; without a password the command goes straight on with {@code NONE}.
 */
class StudioEntryRequestsTest {

    private static final ParticipantId LUNA = new ParticipantId("0190f0f0-0000-7000-8000-000000000001");
    private static final ConnectionId CONN = new ConnectionId("c1");

    private final List<Runnable> pending = new ArrayList<>();
    private final List<String> checked = new ArrayList<>();
    private final List<WorldCommand> sent = new ArrayList<>();
    private int busy;

    private final StudioEntryRequests requests = TestRealtimeBeans.studioEntryRequests(
            (studioId, participant, password) -> {
                checked.add(studioId + "/" + participant.value() + "/" + password);
                return password.equals("1234") ? new EntryGrant.PasswordOk(3) : EntryGrant.PASSWORD_WRONG;
            },
            pending::add);

    private void send(WorldCommand command) {
        if (command instanceof WorldCommand.PrepareStudioEntry prepare) {
            prepare.ready().complete(true);
            return;
        }
        sent.add(command);
    }

    @Test
    void preflightIsEnqueuedBeforeTheAdmissionExecutorCanDelayTheAttempt() {
        var preparations = new ArrayList<WorldCommand>();
        requests.enter(
                LUNA, CONN, EnterStudio.newBuilder().setStudioId("s-1").build(), preparations::add, () -> busy++);
        assertThat(preparations).hasSize(1);
        assertThat(preparations.getFirst()).isInstanceOf(WorldCommand.PrepareStudioEntry.class);
        assertThat(pending).hasSize(1);
        assertThat(checked).isEmpty();
    }

    @Test
    void rejectedPreflightNeverChecksAdmissionOrSendsAnEntry() {
        requests.enter(
                LUNA,
                CONN,
                EnterStudio.newBuilder().setStudioId("s-1").build(),
                command -> {
                    assertThat(command).isInstanceOf(WorldCommand.PrepareStudioEntry.class);
                    ((WorldCommand.PrepareStudioEntry) command).ready().complete(false);
                },
                () -> busy++);
        pending.removeFirst().run();
        assertThat(checked).isEmpty();
        assertThat(sent).isEmpty();
        assertThat(busy).isZero();
    }

    @Test
    void visitSharesTheEntryPoolAndBusyStateButSkipsOutsideRoomPreflight() {
        var visits = new ArrayList<String>();
        var refused = new ArrayList<com.jeeklee.loft.shared.exception.ErrorCode>();
        requests.visit(
                LUNA,
                CONN,
                com.jeeklee.loft.protocol.v1.VisitFriendStudio.newBuilder()
                        .setFriendUserId(LUNA.value())
                        .setPassword("1234")
                        .build(),
                (me, friend) -> {
                    visits.add(friend.value().toString());
                    return new com.jeeklee.loft.social.application.port.FriendVisits.Studio("resolved");
                },
                this::send,
                refused::add,
                () -> busy++);
        assertThat(visits).isEmpty();
        assertThat(sent).isEmpty(); // no PrepareStudioEntry: visits work inside rooms
        enter("other", "");
        assertThat(busy).isEqualTo(1);
        pending.removeFirst().run();
        assertThat(visits).containsExactly(LUNA.value());
        assertThat(sent)
                .containsExactly(new WorldCommand.VisitStudio(LUNA, CONN, "resolved", new EntryGrant.PasswordOk(3)));
        assertThat(refused).isEmpty();
    }

    @Test
    void refusedVisitNeverChecksPasswordsAndReleasesTheSocket() {
        var refused = new ArrayList<com.jeeklee.loft.shared.exception.ErrorCode>();
        requests.visit(
                LUNA,
                CONN,
                com.jeeklee.loft.protocol.v1.VisitFriendStudio.newBuilder()
                        .setFriendUserId(LUNA.value())
                        .build(),
                (me, friend) -> new com.jeeklee.loft.social.application.port.FriendVisits.Refused(
                        com.jeeklee.loft.social.application.port.FriendVisits.Refusal.NOT_FRIEND),
                this::send,
                refused::add,
                () -> busy++);
        pending.removeFirst().run();
        assertThat(refused)
                .extracting(com.jeeklee.loft.shared.exception.ErrorCode::getCode)
                .containsExactly("SOC-009");
        assertThat(checked).isEmpty();
        assertThat(sent).isEmpty();
        enter("s-1", "1234");
        assertThat(pending).hasSize(1);
    }

    @Test
    void malformedFriendIdNeverRunsSocialOrAdmissionAndTheSocketCanRetry() {
        var refused = new ArrayList<com.jeeklee.loft.shared.exception.ErrorCode>();
        requests.visit(
                LUNA,
                CONN,
                com.jeeklee.loft.protocol.v1.VisitFriendStudio.newBuilder()
                        .setFriendUserId("not-a-user")
                        .build(),
                (me, friend) -> {
                    throw new AssertionError("must not resolve malformed IDs");
                },
                this::send,
                refused::add,
                () -> busy++);
        pending.removeFirst().run();
        assertThat(refused)
                .extracting(com.jeeklee.loft.shared.exception.ErrorCode::getCode)
                .containsExactly("COM-400");
        assertThat(checked).isEmpty();
        assertThat(sent).isEmpty();
        enter("s-1", "1234");
        assertThat(pending).hasSize(1);
    }

    @Test
    void failedSocialLookupFailsClosedBeforeAdmissionAndReleasesTheBusyState() {
        requests.visit(
                LUNA,
                CONN,
                com.jeeklee.loft.protocol.v1.VisitFriendStudio.newBuilder()
                        .setFriendUserId(LUNA.value())
                        .build(),
                (me, friend) -> {
                    throw new IllegalStateException("database unavailable");
                },
                this::send,
                error -> {
                    throw new AssertionError("unexpected refusal");
                },
                () -> busy++);
        pending.removeFirst().run();
        assertThat(busy).isEqualTo(1);
        assertThat(checked).isEmpty();
        assertThat(sent).isEmpty();
        enter("s-1", "1234");
        assertThat(pending).hasSize(1);
    }

    @Test
    void ownVisitResolvesOnlyCallerOffThreadAndSharesBusyAdmission() {
        var resolved = new ArrayList<ParticipantId>();
        requests.visitOwn(
                LUNA,
                CONN,
                owner -> {
                    resolved.add(owner);
                    return java.util.Optional.of("own-room");
                },
                this::send,
                error -> {
                    throw new AssertionError(error);
                },
                () -> busy++);
        assertThat(resolved).isEmpty();
        enter("other", "");
        assertThat(busy).isEqualTo(1);
        pending.removeFirst().run();
        assertThat(resolved).containsExactly(LUNA);
        assertThat(checked).containsExactly("own-room/" + LUNA.value() + "/");
        assertThat(sent)
                .containsExactly(new WorldCommand.VisitStudio(LUNA, CONN, "own-room", EntryGrant.PASSWORD_WRONG));
    }

    @Test
    void ownVisitWithoutCurrentAllocationRefusesAndNeverChecksAdmission() {
        var refused = new ArrayList<com.jeeklee.loft.shared.exception.ErrorCode>();
        requests.visitOwn(LUNA, CONN, owner -> java.util.Optional.empty(), this::send, refused::add, () -> busy++);
        pending.removeFirst().run();
        assertThat(refused)
                .extracting(com.jeeklee.loft.shared.exception.ErrorCode::getCode)
                .containsExactly("STU-005");
        assertThat(sent).isEmpty();
        assertThat(checked).isEmpty();
        enter("other", "");
        assertThat(pending).hasSize(1);
    }

    private void enter(String studioId, String password) {
        requests.enter(
                LUNA,
                CONN,
                EnterStudio.newBuilder()
                        .setStudioId(studioId)
                        .setPassword(password)
                        .build(),
                this::send,
                () -> busy++);
    }

    @Test
    void everyAttemptIncludingNoPasswordChecksAdmissionOffActor() {
        enter("s-1", "");

        assertThat(pending).hasSize(1);
        assertThat(sent).isEmpty();
        pending.removeFirst().run();
        assertThat(checked).containsExactly("s-1/" + LUNA.value() + "/");
        assertThat(sent).containsExactly(new WorldCommand.EnterStudio(LUNA, CONN, "s-1", EntryGrant.PASSWORD_WRONG));
    }

    @Test
    void aPasswordIsCheckedOffTheCallerAndOnlyTheGrantReachesTheActor() {
        enter("s-1", "1234");
        assertThat(sent).isEmpty(); // nothing on the socket thread

        pending.remove(0).run();

        assertThat(checked).containsExactly("s-1/" + LUNA.value() + "/1234");
        assertThat(sent).containsExactly(new WorldCommand.EnterStudio(LUNA, CONN, "s-1", new EntryGrant.PasswordOk(3)));
    }

    @Test
    void oneCheckPerSocketAtATime() {
        enter("s-1", "0000");
        enter("s-1", "1111"); // still checking the first

        assertThat(busy).isEqualTo(1);
        assertThat(pending).hasSize(1);
        pending.remove(0).run();
        assertThat(sent).containsExactly(new WorldCommand.EnterStudio(LUNA, CONN, "s-1", EntryGrant.PASSWORD_WRONG));

        enter("s-1", "1234"); // done: the next one is accepted
        assertThat(pending).hasSize(1);
    }

    @Test
    void aFullExecutorRefusesTheRequestAndFreesTheSocket() {
        Executor full = task -> {
            throw new RejectedExecutionException("full");
        };
        StudioEntryRequests saturated = TestRealtimeBeans.studioEntryRequests((s, p, w) -> EntryGrant.NONE, full);
        int[] refused = {0};

        for (int i = 0; i < 2; i++) {
            saturated.enter(
                    LUNA,
                    CONN,
                    EnterStudio.newBuilder()
                            .setStudioId("s-1")
                            .setPassword("1234")
                            .build(),
                    this::send,
                    () -> refused[0]++);
        }

        assertThat(refused[0]).isEqualTo(2); // the first refusal did not leave the socket marked busy
        assertThat(sent).isEmpty();
    }

    @Test
    void aFailedAdmissionNeverReachesTheActorEvenForAnOpenDoor() {
        StudioEntryRequests failing = TestRealtimeBeans.studioEntryRequests(
                (s, p, w) -> {
                    throw new IllegalStateException("database down");
                },
                Runnable::run);

        failing.enter(
                LUNA,
                CONN,
                EnterStudio.newBuilder().setStudioId("s-1").setPassword("1234").build(),
                this::send,
                () -> busy++);

        assertThat(sent).isEmpty();
        assertThat(busy).isEqualTo(1);
    }

    @Test
    void aSecondAttemptWaitsUntilTheFirstReplyIsSentSoRepliesKeepTheirOrder() {
        // S5 M1: the socket stays "checking" until the first command is handed on, so a quick second attempt cannot
        // overtake it on the way to the actor.
        List<Integer> busyWhileSending = new ArrayList<>();
        StudioEntryRequests ordered =
                TestRealtimeBeans.studioEntryRequests((s, p, w) -> EntryGrant.PASSWORD_WRONG, Runnable::run);
        EnterStudio request =
                EnterStudio.newBuilder().setStudioId("s-1").setPassword("0000").build();
        int[] refused = {0};

        ordered.enter(
                LUNA,
                CONN,
                request,
                command -> {
                    if (command instanceof WorldCommand.PrepareStudioEntry prepare) {
                        prepare.ready().complete(true);
                        return;
                    }
                    ordered.enter(LUNA, CONN, request, this::send, () -> refused[0]++);
                    busyWhileSending.add(refused[0]);
                    sent.add(command);
                },
                () -> refused[0]++);

        assertThat(busyWhileSending).containsExactly(1);
        assertThat(sent).containsExactly(new WorldCommand.EnterStudio(LUNA, CONN, "s-1", EntryGrant.PASSWORD_WRONG));

        ordered.enter(LUNA, CONN, request, this::send, () -> refused[0]++); // sent: the next one is accepted
        assertThat(sent).hasSize(2);
    }

    @Test
    void closingShutsThePasswordPoolDown() {
        // S5 M2: the gateway closes it on shutdown; afterwards a password entry is refused as busy, never hangs.
        StudioEntryRequests owned = TestRealtimeBeans.studioEntryRequests((s, p, w) -> EntryGrant.NONE);
        owned.close();
        int[] refused = {0};

        owned.enter(
                LUNA,
                CONN,
                EnterStudio.newBuilder().setStudioId("s-1").setPassword("1234").build(),
                this::send,
                () -> refused[0]++);

        assertThat(refused[0]).isEqualTo(1);
        assertThat(sent).isEmpty();
    }
}
