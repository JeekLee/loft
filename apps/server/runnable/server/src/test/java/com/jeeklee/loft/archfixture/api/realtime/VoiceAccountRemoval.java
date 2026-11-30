package com.jeeklee.loft.archfixture.api.realtime;

import com.jeeklee.loft.archfixture.admin.application.AdminReport;

/** Forbidden: voice account removal is owned by voice API. */
public final class VoiceAccountRemoval {
    private VoiceAccountRemoval() {}

    public static String summary(AdminReport report) {
        return report.summary();
    }
}
