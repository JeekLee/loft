package com.jeeklee.loft.playback.application.service;

import com.jeeklee.loft.playback.application.port.HallSeedAdmin;
import com.jeeklee.loft.playback.application.port.HallSeedLedger;
import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.shared.exception.AbstractException;
import java.util.List;
import java.util.OptionalInt;
import org.springframework.stereotype.Service;

/** One-shot seed using the admin path. Per-id receipts make interrupted startups resumable (H1 R12). */
@Service
public class HallPlaylistSeeder {
    public static final String SEED_KEY = "hall-youtube-v1";
    private static final System.Logger LOG = System.getLogger(HallPlaylistSeeder.class.getName());
    private final HallPlaylistService hall;
    private final HallSeedLedger ledger;
    private final HallSeedAdmin admins;

    public HallPlaylistSeeder(HallPlaylistService hall, HallSeedLedger ledger, HallSeedAdmin admins) {
        this.hall = hall;
        this.ledger = ledger;
        this.admins = admins;
    }

    public void seed(List<String> videoIds) {
        if (videoIds.isEmpty()) {
            LOG.log(System.Logger.Level.INFO, "Hall seed: disabled (no video ids)");
            return;
        }
        if (ledger.completed(SEED_KEY)) {
            LOG.log(System.Logger.Level.INFO, "Hall seed: already completed; playlist unchanged");
            return;
        }
        var admin = admins.find();
        if (admin.isEmpty()) {
            LOG.log(System.Logger.Level.WARNING, "Hall seed: no bootstrap admin yet; retrying next startup");
            return;
        }
        for (String id : videoIds) {
            if (ledger.attempted(SEED_KEY, id)) {
                continue;
            }
            try {
                hall.addYouTube(
                        admin.get(),
                        "https://youtu.be/" + id,
                        OptionalInt.empty(),
                        () -> ledger.record(SEED_KEY, id, "added"));
            } catch (AbstractException e) {
                boolean permanent = e.errorCode() == PlaybackErrorCode.INVALID_YOUTUBE_URL
                        || e.errorCode() == PlaybackErrorCode.VIDEO_NOT_PLAYABLE
                        || e.errorCode() == PlaybackErrorCode.DURATION_OUT_OF_RANGE;
                if (!permanent) {
                    // Stop at the pending id to preserve configured order when the next startup resumes (R16).
                    LOG.log(
                            System.Logger.Level.WARNING,
                            "Hall seed: pending video " + id + " ("
                                    + e.errorCode().code() + "); retrying next startup");
                    return;
                }
                ledger.record(SEED_KEY, id, "skipped");
                LOG.log(
                        System.Logger.Level.WARNING,
                        "Hall seed: skipped video " + id + " (" + e.errorCode().code() + ")");
            }
        }
        ledger.complete(SEED_KEY);
        LOG.log(
                System.Logger.Level.INFO,
                "Hall seed: completed; playlist count="
                        + hall.state(admin.get()).upcoming().size());
    }
}
