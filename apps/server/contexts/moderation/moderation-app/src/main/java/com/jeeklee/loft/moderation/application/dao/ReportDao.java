package com.jeeklee.loft.moderation.application.dao;

import com.jeeklee.loft.moderation.application.dto.ReportCursor;
import com.jeeklee.loft.moderation.domain.model.report.Report;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** Read-only report queries for the admin list. */
public interface ReportDao {

    /**
     * Up to {@code limit} reports, newest first (by {@code createdAt}, then id), strictly after {@code after} in that
     * order (null = from the newest).
     */
    List<Report> newestFirst(@Nullable ReportCursor after, int limit);
}
