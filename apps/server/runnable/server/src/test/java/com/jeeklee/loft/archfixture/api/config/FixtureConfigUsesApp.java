package com.jeeklee.loft.archfixture.api.config;

import com.jeeklee.loft.archfixture.admin.application.AdminReport;

/** Violation: composition-root code outside api.realtime uses a BC's application type. */
public final class FixtureConfigUsesApp {
    private FixtureConfigUsesApp() {}

    public static String summary(AdminReport report) {
        return report.summary();
    }
}
