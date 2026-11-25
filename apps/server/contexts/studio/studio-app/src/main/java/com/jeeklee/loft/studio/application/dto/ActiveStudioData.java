package com.jeeklee.loft.studio.application.dto;

import lombok.NonNull;
import org.jspecify.annotations.Nullable;

public record ActiveStudioData(
        @NonNull StudioData studio, @Nullable MemberName owner, long announcementCount) {
    public static ActiveStudioData of(com.jeeklee.loft.studio.application.service.StudioAdminQueries.ActiveStudio a) {
        return new ActiveStudioData(StudioData.of(a.studio()), a.owner(), a.announcementCount());
    }
}
