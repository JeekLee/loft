package com.jeeklee.loft.studio.application.dto;

import com.jeeklee.loft.studio.domain.model.application.StudioApplication;
import java.time.Instant;
import lombok.NonNull;

public record StudioApplicationData(
        @NonNull String id,
        @NonNull String applicant,
        @NonNull String name,
        @NonNull String intro,
        @NonNull String status,
        @NonNull Instant submittedAt) {
    public static StudioApplicationData of(StudioApplication a) {
        return new StudioApplicationData(
                a.id().value(),
                a.applicant().value(),
                a.name().value(),
                a.intro().value(),
                a.status().name(),
                a.submittedAt());
    }
}
