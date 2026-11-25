package com.jeeklee.loft.moderation.application.service;

import com.jeeklee.loft.moderation.application.dao.ReportDao;
import com.jeeklee.loft.moderation.application.dto.Member;
import com.jeeklee.loft.moderation.application.dto.MemberNickname;
import com.jeeklee.loft.moderation.application.dto.ReportContextView;
import com.jeeklee.loft.moderation.application.dto.ReportCursor;
import com.jeeklee.loft.moderation.application.dto.ReportMessageView;
import com.jeeklee.loft.moderation.application.dto.ReportPage;
import com.jeeklee.loft.moderation.application.dto.ReportSubjectView;
import com.jeeklee.loft.moderation.application.dto.ReportView;
import com.jeeklee.loft.moderation.application.port.Members;
import com.jeeklee.loft.moderation.application.port.ReportableDoorPhotos;
import com.jeeklee.loft.moderation.domain.model.common.MemberId;
import com.jeeklee.loft.moderation.domain.model.report.Report;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The admin report list (planner contract, ruling R13): newest first, keyset-paged. The caller's role is read from
 * identity on every call, not from the session (KI-005).
 */
@Service
@RequiredArgsConstructor
public class ReportAdminService {

    @Transactional(readOnly = true)
    public ReportPage pageForCaller(String viewer, @Nullable String cursor, @Nullable Integer limit) {
        return page(MemberIds.viewer(viewer), cursor, limit);
    }

    public static final int DEFAULT_LIMIT = 20;
    public static final int MAX_LIMIT = 100;

    private final ReportDao reportDao;
    private final Members members;
    private final ReportableDoorPhotos reportableDoorPhotos;

    /**
     * A page of reports for an admin.
     *
     * @param cursor the previous page's {@code nextCursor}, or null for the newest
     * @param limit 1-{@value #MAX_LIMIT}; null = {@value #DEFAULT_LIMIT}
     * @throws com.jeeklee.loft.shared.exception.ForbiddenException {@code COM-403} when {@code viewer} is not an
     *     admin now
     * @throws com.jeeklee.loft.shared.exception.BadRequestException {@code COM-400} limit out of range, {@code
     *     MOD-007} malformed cursor
     */
    @Transactional(readOnly = true)
    public ReportPage page(MemberId viewer, @Nullable String cursor, @Nullable Integer limit) {
        if (!members.find(viewer).map(Member::admin).orElse(false)) {
            throw ExceptionCreator.create(CommonErrorCode.FORBIDDEN);
        }
        int size = limit == null ? DEFAULT_LIMIT : limit;
        if (size < 1 || size > MAX_LIMIT) {
            throw ExceptionCreator.create(CommonErrorCode.INVALID_REQUEST);
        }
        ReportCursor after = cursor == null || cursor.isEmpty() ? null : ReportCursor.decode(cursor);
        // One extra row tells whether another page follows.
        List<Report> rows = reportDao.newestFirst(after, size + 1);
        boolean more = rows.size() > size;
        List<Report> pageRows = more ? rows.subList(0, size) : rows;

        Set<MemberId> ids = new LinkedHashSet<>();
        pageRows.forEach(report -> {
            ids.add(report.reporter());
            ids.add(report.target());
        });
        Map<MemberId, Member> found = members.findAll(ids);
        List<ReportView> items = new ArrayList<>(pageRows.size());
        for (Report report : pageRows) {
            items.add(new ReportView(
                    report.id().value(),
                    report.reporter().value(),
                    displayName(found, report.reporter()),
                    report.target().value(),
                    displayName(found, report.target()),
                    report.reason().name(),
                    report.detail(),
                    ReportContextView.of(report.context()),
                    report.createdAt(),
                    subjectOf(report)));
        }
        String next =
                more ? ReportCursor.after(pageRows.get(pageRows.size() - 1)).encode() : null;
        return new ReportPage(List.copyOf(items), next);
    }

    private ReportSubjectView subjectOf(Report report) {
        var subject = report.subject();
        String studioId = subject.studioId() == null ? null : subject.studioId().value();
        var current = studioId == null
                ? null
                : reportableDoorPhotos.describe(studioId).orElse(null);
        return new ReportSubjectView(
                subject.kind().name(),
                studioId,
                current == null ? null : current.studioName(),
                current == null ? null : current.floor(),
                current == null ? null : current.slot(),
                subject.photoVersion(),
                current == null ? 0 : current.photoVersion(),
                ReportMessageView.of(subject.message()));
    }

    private static @Nullable String displayName(Map<MemberId, Member> found, MemberId id) {
        Member member = found.get(id);
        return member == null
                ? null
                : member.nicknameIfSet().map(MemberNickname::display).orElse(null);
    }
}
