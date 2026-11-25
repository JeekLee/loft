package com.jeeklee.loft.studio.application.dto;

import lombok.NonNull;

public record AllocatedStudioData(@NonNull String studioId, int floor, int slot) {
    public static AllocatedStudioData of(AllocatedStudio a) {
        return new AllocatedStudioData(
                a.studioId().value(),
                a.location().floor().value(),
                a.location().slot().value());
    }
}
