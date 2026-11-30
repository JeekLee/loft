package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.moderation.application.dto.Member;
import com.jeeklee.loft.moderation.application.dto.MemberNickname;
import com.jeeklee.loft.moderation.application.service.ReportContexts;
import com.jeeklee.loft.moderation.domain.model.common.MemberId;
import com.jeeklee.loft.moderation.domain.model.report.ContextPosition;
import com.jeeklee.loft.moderation.domain.model.report.ReportContext;
import com.jeeklee.loft.moderation.infrastructure.external.world.WorldReportContextSource;
import com.jeeklee.loft.world.application.dto.WorldCommand;
import com.jeeklee.loft.world.application.dto.WorldMaps;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.floor.FloorInfo;
import com.jeeklee.loft.world.domain.model.floor.FloorMap;
import com.jeeklee.loft.world.domain.model.presence.Appearance;
import com.jeeklee.loft.world.domain.model.presence.ConnectionId;
import com.jeeklee.loft.world.domain.model.presence.Profile;
import com.jeeklee.loft.world.infrastructure.config.WorldProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** M3 V5 (R12): the report context asks the real world actor where both people are, without blocking it. */
class WorldReportContextSourceTest {

    static final Instant NOW = Instant.parse("2026-11-05T10:00:00Z");
    static final String LUNA = "0190f0f0-0000-7000-8000-000000000001";
    static final String SOL = "0190f0f0-0000-7000-8000-000000000002";

    private final TestWorldRealtime runtime = TestRealtimeBeans.worldRuntime(
            new WorldMaps(openFloor(), openFloor(), openFloor()),
            new WorldProperties(50, Duration.ofSeconds(10), 200, 1000, 10_000, Duration.ofSeconds(10)),
            (socket, message) -> {},
            socket -> {},
            Clock.systemUTC());
    private final ReportContexts source = new ReportContexts(
            new WorldReportContextSource(runtime, Duration.ofMillis(500)), Clock.fixed(NOW, ZoneOffset.UTC));

    @AfterEach
    void stop() {
        runtime.stop();
    }

    private static Member target(String id) {
        return new Member(new MemberId(id), new MemberNickname("솔라", "0002"), false);
    }

    private void join(String user, String connection) {
        runtime.tell(new WorldCommand.Join(
                new ParticipantId(user),
                new Profile("p", "0001", new Appearance("a", "b", "c", "d", "e")),
                new ConnectionId(connection)));
    }

    @Test
    void bothOnTheSameFloorGiveTheFloorAndBothFeet() {
        runtime.start();
        join(LUNA, "a");
        join(SOL, "b");

        ReportContext context = source.capture(new MemberId(LUNA), target(SOL));

        assertThat(context)
                .isEqualTo(new ReportContext(
                        "솔라#0002", NOW, "1", new ContextPosition(48, 48), new ContextPosition(80, 48)));
    }

    @Test
    void presence_flags_do_not_change_report_context_during_disconnect_grace() {
        runtime.start();
        join(LUNA, "a");
        join(SOL, "b");
        runtime.tell(new WorldCommand.SetAway(new ParticipantId(LUNA), new ConnectionId("a"), true));
        runtime.tell(new WorldCommand.Disconnect(new ParticipantId(SOL), new ConnectionId("b")));
        assertThat(source.capture(new MemberId(LUNA), target(SOL)))
                .isEqualTo(new ReportContext(
                        "솔라#0002", NOW, "1", new ContextPosition(48, 48), new ContextPosition(80, 48)));
    }

    @Test
    void aTargetWhoIsNotInTheWorldGivesNoLocation() {
        runtime.start();
        join(LUNA, "a");

        ReportContext context = source.capture(new MemberId(LUNA), target(SOL));

        assertThat(context).isEqualTo(ReportContext.snapshot("솔라#0002", NOW));
    }

    @Test
    void anActorThatDoesNotAnswerInTimeCostsOnlyTheLocation() {
        runtime.start();
        join(LUNA, "a");
        join(SOL, "b");
        CompletableFuture<Void> busy = new CompletableFuture<>();
        runtime.tell(new WorldCommand.Locate(java.util.Set.of(), new CompletableFuture<>() {
            @Override
            public boolean complete(
                    java.util.Map<ParticipantId, com.jeeklee.loft.world.application.dto.Whereabouts> v) {
                busy.join(); // the actor is stuck on something else for a while
                return super.complete(v);
            }
        }));
        ReportContexts impatient = new ReportContexts(
                new WorldReportContextSource(runtime, Duration.ofMillis(100)), Clock.fixed(NOW, ZoneOffset.UTC));

        long started = System.nanoTime();
        ReportContext context = impatient.capture(new MemberId(LUNA), target(SOL));
        busy.complete(null);

        assertThat(context).isEqualTo(ReportContext.snapshot("솔라#0002", NOW));
        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(2));
    }

    /** 10 x 8 tiles, nothing in the way; spawns (48,48) and (80,48). */
    private static FloorMap openFloor() {
        return new FloorMap(
                new FloorInfo(new FloorId("1"), 1, "test"),
                10,
                8,
                32,
                List.of(),
                List.of(new WorldPoint(48, 48), new WorldPoint(80, 48)),
                List.of(),
                List.of(),
                List.of(),
                0);
    }
}
