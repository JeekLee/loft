package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.moderation.application.port.Member;
import com.jeeklee.loft.moderation.application.port.MemberNickname;
import com.jeeklee.loft.moderation.application.port.ReportContextSource;
import com.jeeklee.loft.moderation.domain.model.report.ContextPosition;
import com.jeeklee.loft.moderation.domain.model.common.MemberId;
import com.jeeklee.loft.moderation.domain.model.report.ReportContext;
import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.application.port.RoomId;
import com.jeeklee.loft.world.application.port.Whereabouts;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/**
 * The report context with the world location (ruling R12, M3 V5), replacing moderation's nickname-and-time-only
 * default. It asks the world actor where both people are ({@code WorldCommand.Locate}, answered on the actor thread)
 * and waits for at most {@link #DEFAULT_WAIT} on the request's own thread: the actor never waits for anyone, and a
 * busy or stopped actor only costs the location, never the report.
 *
 * <p>The location is recorded when both are in the same place: the same floor in the open ({@code floorId} = the floor
 * id), or the same studio room ({@code floorId = "studio:<id>"}, positions in the room's coordinates). If the target is
 * not in the world (offline), elsewhere, or the actor did not answer in time, the context has no location.
 */
@Slf4j
@Primary
@Component
public class WorldReportContextSource implements ReportContextSource {

    static final Duration DEFAULT_WAIT = Duration.ofMillis(500);

    private final WorldRuntime world;
    private final Clock clock;
    private final Duration wait;

    @Autowired
    public WorldReportContextSource(WorldRuntime world, Clock clock) {
        this(world, clock, DEFAULT_WAIT);
    }

    WorldReportContextSource(WorldRuntime world, Clock clock, Duration wait) {
        this.world = world;
        this.clock = clock;
        this.wait = wait;
    }

    @Override
    public ReportContext capture(MemberId reporter, Member target) {
        ReportContext context = ReportContext.snapshot(
                target.nicknameIfSet().map(MemberNickname::display).orElse(null), clock.instant());
        ParticipantId from = new ParticipantId(reporter.value());
        ParticipantId about = new ParticipantId(target.id().value());
        Map<ParticipantId, Whereabouts> found = locate(from, about);
        Whereabouts mine = found.get(from);
        Whereabouts theirs = found.get(about);
        if (mine == null || theirs == null || !samePlace(mine, theirs)) {
            return context;
        }
        return context.withLocation(place(mine), position(mine.position()), position(theirs.position()));
    }

    private Map<ParticipantId, Whereabouts> locate(ParticipantId reporter, ParticipantId target) {
        CompletableFuture<Map<ParticipantId, Whereabouts>> answer = new CompletableFuture<>();
        world.tell(new WorldCommand.Locate(Set.of(reporter, target), answer));
        try {
            return answer.get(wait.toNanos(), TimeUnit.NANOSECONDS);
        } catch (TimeoutException e) {
            // An expected degradation (a busy or stopped actor): the report is filed, only without the location.
            log.warn("The world did not say within {} where a report's people are; filed without the location", wait);
            return Map.of();
        } catch (ExecutionException e) {
            log.warn("The world could not say where a report's people are; filed without the location", e);
            return Map.of();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Map.of();
        }
    }

    private static boolean samePlace(Whereabouts a, Whereabouts b) {
        return a.floor().equals(b.floor()) && Objects.equals(a.room(), b.room());
    }

    private static String place(Whereabouts at) {
        @Nullable RoomId room = at.room();
        return room == null ? at.floor().value() : "studio:" + room.studioId();
    }

    private static ContextPosition position(WorldPoint point) {
        return new ContextPosition(point.x(), point.y());
    }
}
