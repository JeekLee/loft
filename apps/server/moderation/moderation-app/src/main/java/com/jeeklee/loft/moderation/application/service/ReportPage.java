package com.jeeklee.loft.moderation.application.service;

import java.util.List;
import org.jspecify.annotations.Nullable;

/** One page of the admin report list; {@code nextCursor} is null on the last page. */
public record ReportPage(List<ReportView> items, @Nullable String nextCursor) {}
