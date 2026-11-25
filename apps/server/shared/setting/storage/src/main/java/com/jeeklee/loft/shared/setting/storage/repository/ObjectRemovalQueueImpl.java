package com.jeeklee.loft.shared.setting.storage.repository;

import com.jeeklee.loft.shared.setting.storage.ObjectRemovalQueue;
import jakarta.persistence.EntityManager;
import java.util.Collection;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class ObjectRemovalQueueImpl implements ObjectRemovalQueue {
    private final EntityManager entityManager;

    @Override
    public void queue(Collection<String> keys) {
        for (String key : keys) {
            entityManager
                    .createNativeQuery("insert into loft.storage_object_removals (object_key) values (?1)"
                            + " on conflict (object_key) do nothing")
                    .setParameter(1, key)
                    .executeUpdate();
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<String> queued(int limit) {
        return entityManager
                .createNativeQuery(
                        "select object_key from loft.storage_object_removals order by queued_at, object_key limit ?1")
                .setParameter(1, limit)
                .getResultList();
    }

    @Override
    public void dequeue(String key) {
        entityManager
                .createNativeQuery("delete from loft.storage_object_removals where object_key = ?1")
                .setParameter(1, key)
                .executeUpdate();
    }
}
