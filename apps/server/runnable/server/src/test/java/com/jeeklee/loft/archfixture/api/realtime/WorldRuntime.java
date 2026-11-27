package com.jeeklee.loft.archfixture.api.realtime;

import com.jeeklee.loft.archfixture.admin.application.AdminReport;

/** An extracted world host must not regain the runnable exception. */
public final class WorldRuntime {
    public String summary(AdminReport report) {
        return report.summary();
    }
}
