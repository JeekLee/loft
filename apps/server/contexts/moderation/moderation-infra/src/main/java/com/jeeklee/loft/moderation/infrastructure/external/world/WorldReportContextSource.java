package com.jeeklee.loft.moderation.infrastructure.external.world;

import com.jeeklee.loft.moderation.application.dto.Member;
import com.jeeklee.loft.moderation.application.dto.MemberNickname;
import com.jeeklee.loft.moderation.application.port.ReportContextSource;
import com.jeeklee.loft.moderation.domain.model.common.MemberId;
import com.jeeklee.loft.moderation.domain.model.report.ContextPosition;
import com.jeeklee.loft.moderation.domain.model.report.ReportContext;
import com.jeeklee.loft.world.api.internal.WorldAccess;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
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
@RequiredArgsConstructor
public class WorldReportContextSource implements ReportContextSource {

    static final Duration DEFAULT_WAIT = Duration.ofMillis(500);

    private final WorldAccess worldAccess;
    private final Clock clock;

    @org.springframework.beans.factory.annotation.Qualifier("worldLookupWait")
    private final Duration wait;

    @Override
    public ReportContext capture(MemberId reporter, Member target) {
        ReportContext context = ReportContext.snapshot(
                target.nicknameIfSet().map(MemberNickname::display).orElse(null), clock.instant());
        String from = reporter.value();
        String about = target.id().value();
        Map<String, WorldAccess.Location> found = locate(from, about);
        WorldAccess.Location mine = found.get(from);
        WorldAccess.Location theirs = found.get(about);
        if (mine == null || theirs == null || !samePlace(mine, theirs)) {
            return context;
        }
        return context.withLocation(
                place(mine), new ContextPosition(mine.x(), mine.y()), new ContextPosition(theirs.x(), theirs.y()));
    }

    private Map<String, WorldAccess.Location> locate(String reporter, String target) {
        var answer = worldAccess.locate(Set.of(reporter, target));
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

    private static boolean samePlace(WorldAccess.Location a, WorldAccess.Location b) {
        return a.floor().equals(b.floor()) && Objects.equals(a.room(), b.room());
    }

    private static String place(WorldAccess.Location at) {
        @Nullable String room = at.room();
        return room == null ? at.floor() : "studio:" + room;
    }
}
