package com.jeeklee.loft.studio.application.dto;

import org.jspecify.annotations.Nullable;

/** Raw announcement form; validation is ordered by the application facade. */
public record AnnouncementForm(
        @Nullable String title,
        @Nullable String body,
        @Nullable String startDate,
        @Nullable String endDate,
        boolean pinned) {}
