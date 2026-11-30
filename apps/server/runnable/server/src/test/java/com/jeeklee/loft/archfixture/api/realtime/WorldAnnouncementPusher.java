package com.jeeklee.loft.archfixture.api.realtime;

import com.jeeklee.loft.archfixture.admin.application.AdminReport;

/** Allowed: the realtime adapter may use a BC's application (and domain) types. */
public final class WorldAnnouncementPusher {
    private WorldAnnouncementPusher() {}

    public static String summary(AdminReport report) {
        return report.summary();
    }
}
