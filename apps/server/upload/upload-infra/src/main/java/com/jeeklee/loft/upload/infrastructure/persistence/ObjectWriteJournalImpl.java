package com.jeeklee.loft.upload.infrastructure.persistence;

import com.jeeklee.loft.upload.application.port.ObjectWriteJournal;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.springframework.stereotype.Repository;

/** {@link ObjectWriteJournal} over {@code loft.image_write_intents} (native SQL: the table has no entity). */
@Repository
class ObjectWriteJournalImpl implements ObjectWriteJournal {
    private final EntityManager entityManager;

    ObjectWriteJournalImpl(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    public void record(String key, Instant startedAt) {
        entityManager
                .createNativeQuery("insert into loft.image_write_intents (object_key, started_at) values (?1, ?2)")
                .setParameter(1, key)
                .setParameter(2, startedAt)
                .executeUpdate();
    }

    public void lock(String key) {
        entityManager
                .createNativeQuery("select object_key from loft.image_write_intents where object_key=?1 for update")
                .setParameter(1, key)
                .getSingleResult();
    }

    public void remove(String key) {
        entityManager
                .createNativeQuery("delete from loft.image_write_intents where object_key=?1")
                .setParameter(1, key)
                .executeUpdate();
    }

    public int claim(Collection<String> keys) {
        if (keys.isEmpty()) {
            return 0;
        }
        // Blocks on a row a reconciliation holds (FOR UPDATE SKIP LOCKED there); once that commits, the row is gone
        // and is not counted, so the caller sees the loss instead of committing a row whose object is being removed.
        return entityManager
                .createNativeQuery("delete from loft.image_write_intents where object_key in (:keys)")
                .setParameter("keys", keys)
                .executeUpdate();
    }

    @SuppressWarnings("unchecked")
    public List<String> abandonedBefore(Instant cutoff, int limit) {
        return entityManager
                .createNativeQuery("select object_key from loft.image_write_intents where started_at < ?1"
                        + " order by started_at, object_key limit ?2 for update skip locked")
                .setParameter(1, cutoff)
                .setParameter(2, limit)
                .getResultList();
    }
}
