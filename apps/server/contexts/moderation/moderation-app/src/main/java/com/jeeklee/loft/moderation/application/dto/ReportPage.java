package com.jeeklee.loft.moderation.application.dto;

import java.util.List;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

/** One page of the admin report list; {@code nextCursor} is null on the last page. */
public record ReportPage(
        @NonNull List<ReportView> items, @Nullable String nextCursor) {}
