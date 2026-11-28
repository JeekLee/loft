package com.jeeklee.loft.archfixture.api.realtime;

import com.jeeklee.loft.archfixture.admin.application.AdminReport;

/** Rejected after PR 5: a restored world adapter may not use a BC's application (and domain) types. */
public final class WorldGateway {
    private WorldGateway() {}

    public static String summary(AdminReport report) {
        return report.summary();
    }
}
