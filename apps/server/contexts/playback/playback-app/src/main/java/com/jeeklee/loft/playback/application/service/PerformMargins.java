package com.jeeklee.loft.playback.application.service;

import com.jeeklee.loft.playback.domain.model.channel.ListenerDelay;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import java.util.Map;

/** One item's untrusted listener reports, confined to its channel lock and discarded at the boundary. */
final class PerformMargins {
    // Adaptation memory is independent of the setting; only effective item D is capped against configured D.
    private static final int MAX_BOOST_MS = ListenerDelay.MAX_MS - ListenerDelay.MIN_MS;

    private final Map<MemberId, Long> lastReports;
    private boolean reported;

    PerformMargins(Map<MemberId, Long> lastReports) {
        this.lastReports = lastReports;
    }

    private boolean late;
    private int worstP01 = Integer.MAX_VALUE;

    boolean accept(MemberId reporter, long now, long chunks, long lateChunks, int min, int p01) {
        if (chunks <= 0 || chunks > 0xffff_ffffL || lateChunks < 0 || lateChunks > chunks || min > p01) {
            return false;
        }
        lastReports.entrySet().removeIf(entry -> now - entry.getValue() >= 4_000);
        Long previous = lastReports.get(reporter);
        if (previous != null && now - previous < 4_000) {
            return false;
        }
        lastReports.put(reporter, now);
        reported = true;
        late |= lateChunks > 0;
        worstP01 = Math.min(worstP01, p01);
        return true;
    }

    int nextBoost(int boost) {
        if (!reported) {
            return boost;
        }
        if (late || worstP01 < 120) {
            long increase = ((Math.max(50L, 120L - worstP01) + 49) / 50) * 50;
            return (int) Math.min(MAX_BOOST_MS, boost + increase);
        }
        if (worstP01 >= 250) {
            return Math.max(0, boost - 50);
        }
        return boost;
    }
}
