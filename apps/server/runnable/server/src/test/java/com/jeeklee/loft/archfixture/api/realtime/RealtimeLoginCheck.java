package com.jeeklee.loft.archfixture.api.realtime;

import com.jeeklee.loft.archfixture.admin.application.AdminReport;

/** A moved identity adapter must not regain the runnable realtime exemption. */
public final class RealtimeLoginCheck {
    public String summary(AdminReport report) {
        return report.summary();
    }
}
