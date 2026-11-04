package com.jeeklee.loft.world.infrastructure.studio;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.studio.application.event.FloorAdded;
import com.jeeklee.loft.studio.application.event.StudioAllocated;
import com.jeeklee.loft.studio.application.event.StudioApplicationApproved;
import com.jeeklee.loft.studio.application.event.StudioApplicationRejected;
import com.jeeklee.loft.studio.application.event.StudioLockChanged;
import com.jeeklee.loft.studio.application.event.StudioRenamed;
import com.jeeklee.loft.studio.application.event.StudioReturned;
import com.jeeklee.loft.studio.application.event.StudioRevoked;
import com.jeeklee.loft.studio.domain.model.ApplicationId;
import com.jeeklee.loft.studio.domain.model.FloorNumber;
import com.jeeklee.loft.studio.domain.model.FloorSlot;
import com.jeeklee.loft.studio.domain.model.MemberId;
import com.jeeklee.loft.studio.domain.model.NoticeId;
import com.jeeklee.loft.studio.domain.model.Reason;
import com.jeeklee.loft.studio.domain.model.StudioId;
import com.jeeklee.loft.studio.domain.model.StudioName;
import com.jeeklee.loft.world.application.port.StudioDirectory;
import com.jeeklee.loft.world.application.port.StudioFeed;
import com.jeeklee.loft.world.application.port.StudioNotice;
import com.jeeklee.loft.world.domain.model.FloorId;
import com.jeeklee.loft.world.domain.model.ParticipantId;
import com.jeeklee.loft.world.domain.model.StudioEntry;
import com.jeeklee.loft.world.domain.model.StudioInfo;
import com.jeeklee.loft.world.domain.model.StudioKind;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executor;
import org.junit.jupiter.api.Test;

/**
 * Committed studio events → the world's studio feed (M4 S5). State changes are re-read from the directory when they
 * run, so the last one told always carries the newest committed state; ends and floors go straight through.
 */
class StudioEventRelayTest {

    private static final String OWNER = "0190a3b2-0000-7000-8000-000000000001";
    private static final String STUDIO = "0190a3b2-0000-7000-8000-0000000000aa";

    private final Map<String, StudioEntry> active = new HashMap<>();
    private final List<String> fed = new ArrayList<>();
    private final List<Runnable> queued = new ArrayList<>();
    private final Executor queue = queued::add;

    private final StudioDirectory directory = new StudioDirectory() {
        @Override
        public Loaded load() {
            return new Loaded(List.copyOf(active.values()), List.of(new FloorId("2")));
        }

        @Override
        public Optional<StudioEntry> find(String studioId) {
            return Optional.ofNullable(active.get(studioId));
        }
    };

    private final StudioFeed feed = new StudioFeed() {
        @Override
        public void changed(StudioEntry studio) {
            fed.add("changed " + studio.info().name() + " locked="
                    + studio.info().locked() + " v" + studio.lockVersion());
        }

        @Override
        public void closed(String studioId) {
            fed.add("closed " + studioId);
        }

        @Override
        public void floorAdded(FloorId floor) {
            fed.add("floor " + floor.value());
        }

        @Override
        public void notice(ParticipantId participant, StudioNotice notice) {
            fed.add("notice " + participant.value() + " " + notice);
        }
    };

    private final StudioEventRelay relay = new StudioEventRelay(directory, feed, queue);

    @Test
    void anAllocationRenameOrLockChangeTellsTheStudioAsItIsWhenTheTaskRuns() {
        relay.onAllocated(new StudioAllocated(
                new StudioId(STUDIO), new MemberId(OWNER), FloorSlot.of(2, 1), StudioName.of("첫 이름")));
        relay.onRenamed(new StudioRenamed(
                new StudioId(STUDIO), FloorSlot.of(2, 1), StudioName.of("첫 이름"), StudioName.of("새 이름")));
        relay.onLockChanged(new StudioLockChanged(new StudioId(STUDIO), true, 1));
        assertThat(fed).isEmpty(); // nothing on the committing thread

        active.put(STUDIO, entry("새 이름", true, 1)); // the newest committed state
        runQueued();

        assertThat(fed)
                .containsExactly(
                        "changed 새 이름 locked=true v1", "changed 새 이름 locked=true v1", "changed 새 이름 locked=true v1");
    }

    @Test
    void aChangeOfAStudioThatHasEndedMeanwhileClosesIt() {
        relay.onRenamed(new StudioRenamed(
                new StudioId(STUDIO), FloorSlot.of(2, 1), StudioName.of("첫 이름"), StudioName.of("새 이름")));
        runQueued(); // revoked before the task ran: no longer active

        assertThat(fed).containsExactly("closed " + STUDIO);
    }

    @Test
    void aRevokeClosesTheStudioAndNotifiesTheFormerOwner() {
        relay.onRevoked(new StudioRevoked(
                new StudioId(STUDIO),
                new MemberId(OWNER),
                FloorSlot.of(3, 4),
                StudioName.of("루나의 방"),
                Reason.of("규칙 위반"),
                new NoticeId("0190a3b2-0000-7000-8000-0000000000c1")));
        runQueued();

        assertThat(fed)
                .containsExactly(
                        "closed " + STUDIO,
                        "notice " + OWNER + " "
                                + new StudioNotice(
                                        "0190a3b2-0000-7000-8000-0000000000c1",
                                        StudioNotice.Kind.REVOKED,
                                        "루나의 방",
                                        "규칙 위반",
                                        3,
                                        4));
    }

    @Test
    void aReturnClosesTheStudio() {
        relay.onReturned(new StudioReturned(
                new StudioId(STUDIO), new MemberId(OWNER), FloorSlot.of(2, 1), StudioName.of("루나의 방")));
        runQueued();

        assertThat(fed).containsExactly("closed " + STUDIO);
    }

    @Test
    void aNewFloorIsAdded() {
        relay.onFloorAdded(new FloorAdded(new FloorNumber(3)));
        runQueued();

        assertThat(fed).containsExactly("floor 3");
    }

    @Test
    void approvalsAndRejectionsNotifyTheApplicant() {
        relay.onApproved(new StudioApplicationApproved(
                new ApplicationId("0190a3b2-0000-7000-8000-0000000000b1"),
                new MemberId(OWNER),
                new StudioId(STUDIO),
                FloorSlot.of(3, 1),
                StudioName.of("루나의 방"),
                new NoticeId("0190a3b2-0000-7000-8000-0000000000c2")));
        relay.onRejected(new StudioApplicationRejected(
                new ApplicationId("0190a3b2-0000-7000-8000-0000000000b2"),
                new MemberId(OWNER),
                StudioName.of("다른 방"),
                Reason.of("이름이 부적절해요"),
                new NoticeId("0190a3b2-0000-7000-8000-0000000000c3")));
        runQueued();

        assertThat(fed)
                .containsExactly(
                        "notice " + OWNER + " "
                                + new StudioNotice(
                                        "0190a3b2-0000-7000-8000-0000000000c2",
                                        StudioNotice.Kind.APPROVED,
                                        "루나의 방",
                                        null,
                                        3,
                                        1),
                        "notice " + OWNER + " "
                                + new StudioNotice(
                                        "0190a3b2-0000-7000-8000-0000000000c3",
                                        StudioNotice.Kind.REJECTED,
                                        "다른 방",
                                        "이름이 부적절해요",
                                        0,
                                        0));
    }

    @Test
    void aFailingTaskDoesNotStopTheOnesAfterIt() {
        StudioEventRelay failing = new StudioEventRelay(
                new StudioDirectory() {
                    @Override
                    public Loaded load() {
                        throw new IllegalStateException("database down");
                    }

                    @Override
                    public Optional<StudioEntry> find(String studioId) {
                        throw new IllegalStateException("database down");
                    }
                },
                feed,
                queue);
        failing.onAllocated(new StudioAllocated(
                new StudioId(STUDIO), new MemberId(OWNER), FloorSlot.of(2, 1), StudioName.of("첫 이름")));
        failing.onFloorAdded(new FloorAdded(new FloorNumber(3)));
        runQueued();

        assertThat(fed).containsExactly("floor 3");
    }

    private void runQueued() {
        List<Runnable> tasks = List.copyOf(queued);
        queued.clear();
        tasks.forEach(Runnable::run);
    }

    private static StudioEntry entry(String name, boolean locked, long lockVersion) {
        return new StudioEntry(
                new StudioInfo(
                        STUDIO, name, new ParticipantId(OWNER), locked, new FloorId("2"), 1, StudioKind.ALLOCATED),
                lockVersion);
    }
}
