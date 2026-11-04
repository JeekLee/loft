package dev.jeeklee.loft.archfixture.playback.application;

import dev.jeeklee.loft.archfixture.admin.application.AdminReport;

/** Violation: playback → admin is not in the CONTEXT_MAP allow-list (only admin → playback is). */
public final class QueueReportsToAdmin {
    public AdminReport report() {
        return new AdminReport("queue");
    }
}
