package com.jeeklee.loft.playback.infrastructure.persistence;

import com.jeeklee.loft.playback.application.port.HallSeedLedger;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Success receipts join PlaybackEngine's transaction (REQUIRED); standalone skipped/final receipts commit here. */
@Repository
@Transactional
class HallSeedLedgerImpl implements HallSeedLedger {
    private final EntityManager em;

    HallSeedLedgerImpl(EntityManager em) {
        this.em = em;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean completed(String key) {
        return !em.createNativeQuery("select seed_key from loft.hall_playlist_seeds where seed_key = :key")
                .setParameter("key", key)
                .getResultList()
                .isEmpty();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean attempted(String key, String videoId) {
        return !em.createNativeQuery(
                        "select video_id from loft.hall_playlist_seed_receipts where seed_key = :key and video_id = :id")
                .setParameter("key", key)
                .setParameter("id", videoId)
                .getResultList()
                .isEmpty();
    }

    @Override
    public void record(String key, String videoId, String outcome) {
        em.createNativeQuery(
                        "insert into loft.hall_playlist_seed_receipts (seed_key, video_id, outcome) values (:key, :id, :outcome)")
                .setParameter("key", key)
                .setParameter("id", videoId)
                .setParameter("outcome", outcome)
                .executeUpdate();
    }

    @Override
    public void complete(String key) {
        em.createNativeQuery("insert into loft.hall_playlist_seeds (seed_key) values (:key)")
                .setParameter("key", key)
                .executeUpdate();
    }
}
