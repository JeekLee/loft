package com.jeeklee.loft.archfixture.api.realtime;

import com.jeeklee.loft.archfixture.admin.application.AdminReport;

/** Rejected: report context wiring belongs to moderation. */
public final class WorldAudienceBeans {
    private WorldAudienceBeans() {}

    public static String summary(AdminReport report) {
        return report.summary();
    }
}
