package com.jeeklee.loft.moderation.application.port;

import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/** One atomic lookup of the people in a report; unavailable locations are omitted. */
public interface ReportLocations {
    Map<String, Location> locate(Set<String> users);

    record Location(String floor, @Nullable String room, int x, int y) {}
}
