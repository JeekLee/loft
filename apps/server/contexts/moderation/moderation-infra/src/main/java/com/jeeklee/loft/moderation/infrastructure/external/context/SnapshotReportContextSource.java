package com.jeeklee.loft.moderation.infrastructure.external.context;

import com.jeeklee.loft.moderation.application.port.Member;
import com.jeeklee.loft.moderation.application.port.MemberNickname;
import com.jeeklee.loft.moderation.application.port.ReportContextSource;
import com.jeeklee.loft.moderation.domain.model.common.MemberId;
import com.jeeklee.loft.moderation.domain.model.report.ReportContext;
import java.time.Clock;
import org.springframework.stereotype.Component;

/**
 * The minimal report context: the target's nickname as it is now ({@code name#tag}) and the time. The world location
 * (floor, both positions) needs the world actor, which only the composition root may reach: M3 V5 adds a {@code
 * @Primary} {@link ReportContextSource} there that adds it ({@link ReportContext#withLocation}).
 */
@Component
class SnapshotReportContextSource implements ReportContextSource {

    private final Clock clock;

    SnapshotReportContextSource(Clock clock) {
        this.clock = clock;
    }

    @Override
    public ReportContext capture(MemberId reporter, Member target) {
        return ReportContext.snapshot(
                target.nicknameIfSet().map(MemberNickname::display).orElse(null), clock.instant());
    }
}
