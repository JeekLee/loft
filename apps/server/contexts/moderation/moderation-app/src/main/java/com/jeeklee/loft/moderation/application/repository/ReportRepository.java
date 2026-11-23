package com.jeeklee.loft.moderation.application.repository;

import com.jeeklee.loft.moderation.domain.model.report.Report;

/** Port for the {@link Report} aggregate. Reports are only added (handled by hand, never edited). Reads: {@code ReportDao}. */
public interface ReportRepository {

    void add(Report report);
}
