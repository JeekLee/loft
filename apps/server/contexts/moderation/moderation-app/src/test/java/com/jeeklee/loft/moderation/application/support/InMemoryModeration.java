package com.jeeklee.loft.moderation.application.support;

import com.jeeklee.loft.moderation.application.dao.ReportCursor;
import com.jeeklee.loft.moderation.application.dao.ReportDao;
import com.jeeklee.loft.moderation.application.repository.ReportRepository;
import com.jeeklee.loft.moderation.domain.model.report.Report;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** Reports in memory, behaving like the JPA adapters (same ordering). */
public final class InMemoryModeration implements ReportRepository, ReportDao {

    private static final Comparator<Report> NEWEST_FIRST = Comparator.comparing(Report::createdAt)
            .thenComparing(r -> r.id().value()) // hex text order = PostgreSQL uuid order (UUID.compareTo is signed)
            .reversed();

    private final List<Report> reports = new ArrayList<>();

    @Override
    public void add(Report report) {
        reports.add(report);
    }

    public List<Report> reports() {
        return List.copyOf(reports);
    }

    @Override
    public List<Report> newestFirst(@Nullable ReportCursor after, int limit) {
        return reports.stream()
                .sorted(NEWEST_FIRST)
                .filter(r -> after == null
                        || r.createdAt().isBefore(after.createdAt())
                        || (r.createdAt().equals(after.createdAt())
                                && r.id().value().compareTo(after.id().value()) < 0))
                .limit(limit)
                .toList();
    }
}
