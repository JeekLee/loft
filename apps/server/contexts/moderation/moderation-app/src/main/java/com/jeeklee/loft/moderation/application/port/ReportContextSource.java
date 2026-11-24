package com.jeeklee.loft.moderation.application.port;

import com.jeeklee.loft.moderation.application.dto.Member;
import com.jeeklee.loft.moderation.domain.model.common.MemberId;
import com.jeeklee.loft.moderation.domain.model.report.ReportContext;

/**
 * Builds the context stored with a report, server-side (ruling R12). The moderation-infra implementation captures the
 * target's nickname snapshot and the time; the world location (floor, both positions) is added by an implementation
 * in the composition root that reads the world actor (M3 V5).
 */
public interface ReportContextSource {

    ReportContext capture(MemberId reporter, Member target);
}
