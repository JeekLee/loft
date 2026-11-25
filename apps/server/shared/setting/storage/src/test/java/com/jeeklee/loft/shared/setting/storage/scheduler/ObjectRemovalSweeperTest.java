package com.jeeklee.loft.shared.setting.storage.scheduler;

import static org.mockito.Mockito.*;

import com.jeeklee.loft.shared.setting.storage.ImageObjects;
import com.jeeklee.loft.shared.setting.storage.ObjectRemovals;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class ObjectRemovalSweeperTest {
    @Test
    void reconcilesBeforeDrainingRemovals() {
        var images = mock(ImageObjects.class);
        var removals = mock(ObjectRemovals.class);
        var sweeper = new ObjectRemovalSweeper(removals, images, Duration.ofMinutes(10));
        try {
            sweeper.sweep();
            var order = inOrder(images, removals);
            order.verify(images).reconcile();
            order.verify(removals).removeQueuedObjects();
        } finally {
            sweeper.destroy();
        }
    }

    @Test
    void reconciliationFailureIsCaughtAndLeavesTheQueueForTheNextSweep() {
        var images = mock(ImageObjects.class);
        var removals = mock(ObjectRemovals.class);
        when(images.reconcile()).thenThrow(new IllegalStateException("database unavailable"));
        var sweeper = new ObjectRemovalSweeper(removals, images, Duration.ofMinutes(10));
        try {
            sweeper.sweep();
            verifyNoInteractions(removals);
        } finally {
            sweeper.destroy();
        }
    }
}
