package com.jeeklee.loft.archfixture.api.realtime;

import com.jeeklee.loft.archfixture.admin.application.AdminReport;

/** Forbidden: social push is owned by social API. */
public final class WorldFriendNotifier {
    private WorldFriendNotifier() {}

    public static String summary(AdminReport report) {
        return report.summary();
    }
}
