package com.jeeklee.loft.moderation.infrastructure.external.world;

import com.jeeklee.loft.moderation.application.port.ReportLocations;
import com.jeeklee.loft.world.api.internal.WorldAccess;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/** Bounded atomic world lookup; a busy or failed actor costs only the report location. */
@Slf4j
@Component
@RequiredArgsConstructor
public class WorldReportContextSource implements ReportLocations {
    private final WorldAccess worldAccess;

    @org.springframework.beans.factory.annotation.Qualifier("worldLookupWait")
    private final Duration wait;

    @Override
    public Map<String, Location> locate(Set<String> users) {
        var answer = worldAccess.locate(users);
        try {
            return answer.get(wait.toNanos(), TimeUnit.NANOSECONDS).entrySet().stream()
                    .collect(Collectors.toMap(Map.Entry::getKey, entry -> {
                        var at = entry.getValue();
                        return new Location(at.floor(), at.room(), at.x(), at.y());
                    }));
        } catch (TimeoutException e) {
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
}
