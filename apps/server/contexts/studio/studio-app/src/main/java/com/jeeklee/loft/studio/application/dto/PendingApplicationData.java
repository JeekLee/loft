package com.jeeklee.loft.studio.application.dto;

import lombok.NonNull;
import org.jspecify.annotations.Nullable;

public record PendingApplicationData(
        @NonNull StudioApplicationData application,
        @Nullable MemberName applicant) {
    public static PendingApplicationData of(
            com.jeeklee.loft.studio.application.service.StudioAdminQueries.PendingApplication a) {
        return new PendingApplicationData(StudioApplicationData.of(a.application()), a.applicant());
    }
}
