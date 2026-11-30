package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.shared.support.realtime.RealtimeConnections;
import com.jeeklee.loft.shared.support.realtime.RealtimeProperties;
import com.jeeklee.loft.shared.support.realtime.RealtimeSendOverflow;

/** {@link RealtimeConnections} for unit tests. */
final class RealtimeTestConnections {

    private RealtimeTestConnections() {}

    /** Default limits; closes run inline on the caller's thread, so tests can verify them right away. */
    static RealtimeConnections inline() {
        return new RealtimeConnections(
                RealtimeConnections.SendLimits.from(RealtimeProperties.defaults()),
                new RealtimeConnections.CloseThreads(Runnable::run),
                RealtimeSendOverflow.CLOSE,
                java.util.List.of());
    }
}
