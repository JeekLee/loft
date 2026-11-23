package com.jeeklee.loft.shared.storage;

import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;

/** Best effort deletion after commit, with retry of queued failures and protection for live references. */
@Service
public class ObjectRemovals {
    private static final int REMOVAL_BATCH = 100;
    private final ObjectRemovalQueue removals;
    private final ObjectStore objects;
    private final List<StoredObjectReferences> references;
    private final TransactionOperations transaction;

    @Autowired
    public ObjectRemovals(
            ObjectRemovalQueue removals,
            ObjectStore objects,
            ObjectProvider<StoredObjectReferences> references,
            PlatformTransactionManager transactions) {
        this(removals, objects, references.orderedStream().toList(), requiresNew(transactions));
    }

    public ObjectRemovals(
            ObjectRemovalQueue removals,
            ObjectStore objects,
            List<StoredObjectReferences> references,
            TransactionOperations transaction) {
        this.removals = removals;
        this.objects = objects;
        this.references = List.copyOf(references);
        this.transaction = transaction;
    }

    public int removeQueuedObjects() {
        int removed = 0;
        while (true) {
            List<String> keys = transaction.execute(status -> removals.queued(REMOVAL_BATCH));
            if (keys == null || keys.isEmpty()) {
                return removed;
            }
            Removal batch = removeObjects(keys);
            removed += batch.removed();
            if (batch.failed() > 0) {
                return removed; // the store is failing; keep the rest for the next run
            }
        }
    }

    /** Removes the queued {@code keys} now, best effort (what fails stays queued). */
    public Removal removeObjects(List<String> keys) {
        int removed = 0;
        int failed = 0;
        for (String key : keys) {
            if (!inUse(key)) {
                try {
                    objects.delete(key);
                    removed++;
                } catch (ObjectStoreException e) {
                    failed++;
                    continue;
                }
            }
            try {
                transaction.executeWithoutResult(status -> removals.dequeue(key));
            } catch (RuntimeException e) {
                failed++; // still queued: the next run removes it again (deleting a missing key succeeds)
            }
        }
        return new Removal(removed, failed);
    }

    private boolean inUse(String key) {
        return references.stream().anyMatch(reference -> reference.inUse(key));
    }

    private static TransactionTemplate requiresNew(PlatformTransactionManager transactions) {
        TransactionTemplate template = new TransactionTemplate(transactions);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return template;
    }

    public record Removal(int removed, int failed) {}
}
