package com.jeeklee.loft.moderation.application.service;

import com.jeeklee.loft.moderation.application.dto.Member;
import com.jeeklee.loft.moderation.application.dto.MemberNickname;
import com.jeeklee.loft.moderation.application.port.ReportContextSource;
import com.jeeklee.loft.moderation.application.port.ReportLocations;
import com.jeeklee.loft.moderation.domain.model.common.MemberId;
import com.jeeklee.loft.moderation.domain.model.report.ContextPosition;
import com.jeeklee.loft.moderation.domain.model.report.ReportContext;
import java.time.Clock;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/** Composes the nickname/time snapshot and same-space coordinates for every report subject. */
@Service
@RequiredArgsConstructor
public class ReportContexts implements ReportContextSource {
    private final ReportLocations reportLocations;
    private final Clock clock;

    @Override
    public ReportContext capture(MemberId reporter, Member target) {
        ReportContext context = ReportContext.snapshot(
                target.nicknameIfSet().map(MemberNickname::display).orElse(null), clock.instant());
        String from = reporter.value();
        String about = target.id().value();
        Map<String, ReportLocations.Location> found = reportLocations.locate(Set.of(from, about));
        ReportLocations.Location mine = found.get(from);
        ReportLocations.Location theirs = found.get(about);
        if (mine == null || theirs == null || !samePlace(mine, theirs)) {
            return context;
        }
        return context.withLocation(
                place(mine), new ContextPosition(mine.x(), mine.y()), new ContextPosition(theirs.x(), theirs.y()));
    }

    private static boolean samePlace(ReportLocations.Location a, ReportLocations.Location b) {
        return a.floor().equals(b.floor()) && Objects.equals(a.room(), b.room());
    }

    private static String place(ReportLocations.Location at) {
        @Nullable String room = at.room();
        return room == null ? at.floor() : "studio:" + room;
    }
}
