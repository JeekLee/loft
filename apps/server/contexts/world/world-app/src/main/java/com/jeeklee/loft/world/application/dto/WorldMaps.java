package com.jeeklee.loft.world.application.dto;

import com.jeeklee.loft.world.domain.model.floor.FloorMap;
import java.util.Map;
import java.util.Objects;
import lombok.NonNull;

/** Hall, allocation-floor template and studio interiors, indexed by studio design wire id. */
public record WorldMaps(
        @NonNull FloorMap hall,
        @NonNull FloorMap floorTemplate,
        @NonNull FloorMap studio,
        @NonNull Map<String, FloorMap> studioDesigns) {
    /** World-owned design to map-id contract, also used by the startup loader. */
    public static final Map<String, String> STUDIO_MAP_IDS = Map.of(
            "default",
            "studio",
            "listening",
            "studio-listening",
            "recording",
            "studio-recording",
            "vinyl",
            "studio-vinyl",
            "live",
            "studio-live");

    public WorldMaps {
        studioDesigns = Map.copyOf(studioDesigns);
    }

    /** Test convenience constructor with only the default interior map. */
    public WorldMaps(FloorMap hall, FloorMap floorTemplate, FloorMap studio) {
        this(hall, floorTemplate, studio, Map.of("default", studio));
    }

    public FloorMap studio(String design) {
        return Objects.requireNonNull(studioDesigns.get(design), "Missing studio design map: " + design);
    }
}
