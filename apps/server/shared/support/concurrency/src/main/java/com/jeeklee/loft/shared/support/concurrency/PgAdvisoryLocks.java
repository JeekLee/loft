package com.jeeklee.loft.shared.support.concurrency;

import com.jeeklee.loft.shared.lock.LockNamespace;
import jakarta.persistence.EntityManager;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** PostgreSQL owns these locks until the current transaction commits or rolls back. */
@Component
@RequiredArgsConstructor
public class PgAdvisoryLocks {
    private final EntityManager entityManager;

    public void lock(LockNamespace namespace, String key) {
        lockAll(namespace, List.of(key));
    }

    /** ADR-0030: acquire distinct computed signed bigint keys in ascending order, never input/UUID order. */
    public void lockAll(LockNamespace namespace, Collection<String> keys) {
        requireTransaction();
        Objects.requireNonNull(namespace);
        if (keys.isEmpty()) return;
        String[] names = keys.stream()
                .map(key -> namespace.value() + ":" + Objects.requireNonNull(key))
                .toArray(String[]::new);
        // PostgreSQL hashtextextended provides the one key scheme for annotations and programmatic callers.
        @SuppressWarnings("unchecked")
        List<Long> hashes = entityManager
                .createNativeQuery(
                        "select distinct hashtextextended(k, 0) as h from unnest(cast(:keys as text[])) as k order by h",
                        Long.class)
                .setParameter("keys", names)
                .getResultList();
        for (Long hash : hashes) {
            // Transaction-scoped PostgreSQL advisory lock; no explicit unlock, lease or new transaction.
            entityManager
                    .createNativeQuery("select 1 from pg_advisory_xact_lock(:key)")
                    .setParameter("key", hash)
                    .getSingleResult();
        }
    }

    static void requireTransaction() {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Advisory locks require an active transaction");
        }
    }
}
