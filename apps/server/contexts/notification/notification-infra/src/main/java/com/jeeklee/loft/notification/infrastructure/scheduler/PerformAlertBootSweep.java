package com.jeeklee.loft.notification.infrastructure.scheduler;

import com.jeeklee.loft.notification.application.service.FriendPerformAlerts;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

/**
 * M22 R19: perform stages live in memory, so after a restart no stored perform alert can still be live. Runs before
 * the web server opens (a lower lifecycle phase), so no new perform can start before the sweep and be ended by it.
 */
@Component
class PerformAlertBootSweep implements SmartLifecycle {
    private static final System.Logger LOG = System.getLogger(PerformAlertBootSweep.class.getName());
    private final FriendPerformAlerts alerts;
    private volatile boolean running;

    PerformAlertBootSweep(FriendPerformAlerts alerts) {
        this.alerts = alerts;
    }

    @Override
    public void start() {
        int ended = alerts.endAllLive();
        LOG.log(System.Logger.Level.INFO, "Ended " + ended + " live friend perform alerts at boot");
        running = true;
    }

    @Override
    public void stop() {
        running = false;
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public int getPhase() {
        return 0;
    }
}
