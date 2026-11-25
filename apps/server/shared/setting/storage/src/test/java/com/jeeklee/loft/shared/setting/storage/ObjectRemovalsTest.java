package com.jeeklee.loft.shared.setting.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.shared.setting.storage.config.StorageBeanDependencies;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionOperations;

class ObjectRemovalsTest {
    private final MemoryQueue queue = new MemoryQueue();
    private final ObjectStore objects = mock(ObjectStore.class);

    private ObjectRemovals removals(StoredObjectReferences... references) {
        return new ObjectRemovals(
                queue,
                objects,
                List.of(references),
                new StorageBeanDependencies.StorageTransactions(TransactionOperations.withoutTransaction()));
    }

    @Test
    void springCanWireStorageWithoutAnyOwningBoundedContext() {
        new ApplicationContextRunner()
                .withUserConfiguration(ObjectRemovals.class)
                .withBean(ObjectRemovalQueue.class, () -> queue)
                .withBean(ObjectStore.class, () -> objects)
                .withBean(PlatformTransactionManager.class, () -> mock(PlatformTransactionManager.class))
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(ObjectRemovals.class));
    }

    @Test
    void noReferenceBeansIsValidAndAllBatchesAreDrained() {
        queue.queue(IntStream.range(0, 205).mapToObj(i -> "key-" + i).toList());
        assertThat(removals().removeQueuedObjects()).isEqualTo(205);
        assertThat(queue.keys).isEmpty();
        verify(objects, times(205)).delete(anyString());
        assertThat(queue.reads).isEqualTo(4);
    }

    @Test
    void anyLiveReferenceProtectsAKeyAndOnlyDequeuesIt() {
        queue.queue(List.of("live", "released"));
        assertThat(removals(key -> false, key -> key.equals("live")).removeQueuedObjects())
                .isEqualTo(1);
        verify(objects, never()).delete("live");
        verify(objects).delete("released");
        assertThat(queue.keys).isEmpty();
    }

    @Test
    void storeFailureKeepsTheIntentAndStopsAfterThatBatch() {
        queue.queue(IntStream.range(0, 101).mapToObj(i -> "key-" + i).toList());
        doThrow(new ObjectStoreException("unavailable")).when(objects).delete("key-0");
        assertThat(removals().removeQueuedObjects()).isEqualTo(99);
        assertThat(queue.keys).containsExactly("key-0", "key-100");
        assertThat(queue.reads).isEqualTo(1);
        doNothing().when(objects).delete("key-0");
        assertThat(removals().removeQueuedObjects()).isEqualTo(2);
        assertThat(queue.keys).isEmpty();
    }

    @Test
    void failedDequeueStaysQueuedForAnIdempotentRetry() {
        queue.queue(List.of("released"));
        queue.failDequeue = true;
        assertThat(removals().removeQueuedObjects()).isEqualTo(1);
        assertThat(queue.keys).containsExactly("released");
        queue.failDequeue = false;
        assertThat(removals().removeQueuedObjects()).isEqualTo(1);
        verify(objects, times(2)).delete("released");
    }

    @Test
    void immediateCleanupTouchesOnlyTheRequestedKeys() {
        queue.queue(List.of("backlog", "request"));
        assertThat(removals().removeObjects(List.of("request")).removed()).isEqualTo(1);
        assertThat(queue.keys).containsExactly("backlog");
        verify(objects, never()).delete("backlog");
    }

    @Test
    void failingReferenceLookupNeverDeletesOrDequeues() {
        queue.queue(List.of("unknown"));
        assertThatThrownBy(() -> removals(key -> {
                            throw new IllegalStateException("database unavailable");
                        })
                        .removeQueuedObjects())
                .isInstanceOf(IllegalStateException.class);
        assertThat(queue.keys).containsExactly("unknown");
        verifyNoInteractions(objects);
    }

    private static class MemoryQueue implements ObjectRemovalQueue {
        final Set<String> keys = new LinkedHashSet<>();
        boolean failDequeue;
        int reads;

        public void queue(Collection<String> keys) {
            this.keys.addAll(keys);
        }

        public List<String> queued(int limit) {
            reads++;
            return keys.stream().limit(limit).toList();
        }

        public void dequeue(String key) {
            if (failDequeue) throw new IllegalStateException("dequeue failed");
            keys.remove(key);
        }
    }
}
