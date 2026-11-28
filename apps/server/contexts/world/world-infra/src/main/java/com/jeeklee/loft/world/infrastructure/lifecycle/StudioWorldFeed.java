package com.jeeklee.loft.world.infrastructure.lifecycle;

import com.jeeklee.loft.world.application.dto.WorldCommand;
import com.jeeklee.loft.world.application.port.StudioDirectory;
import com.jeeklee.loft.world.application.port.StudioFeed;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.studio.StudioEntry;
import com.jeeklee.loft.world.infrastructure.runtime.WorldRuntime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * The studio directory into the world actor (M4 S5). At start, before the web server opens, the whole directory is
 * read and told as {@code LoadDirectory}: the allocation floors (floor 2 always exists, R2) and the studios. Then
 * {@code world-infra}'s relay calls this {@link StudioFeed} for each committed studio change, in order.
 *
 */
@Component
@RequiredArgsConstructor
public class StudioWorldFeed implements StudioFeed {

    private final WorldRuntime worldRuntime;

    private final java.util.List<java.util.concurrent.CompletableFuture<Void>> covered = new java.util.ArrayList<>();
    private final java.util.List<WorldCommand> buffered = new java.util.ArrayList<>();
    private boolean loading;
    private boolean collecting;

    @Override
    public synchronized void beginBootstrap() {
        loading = true;
        collecting = true;
        covered.clear();
        buffered.clear();
    }

    @Override
    public synchronized java.util.concurrent.CompletableFuture<Void> trackDelta() {
        var completion = new java.util.concurrent.CompletableFuture<Void>();
        if (collecting) covered.add(completion);
        return completion;
    }

    @Override
    public void completeBootstrap(StudioDirectory.Loaded loaded) {
        java.util.concurrent.CompletableFuture<?>[] watermark;
        synchronized (this) {
            collecting = false;
            watermark = covered.toArray(java.util.concurrent.CompletableFuture<?>[]::new);
            worldRuntime.tell(new WorldCommand.LoadDirectory(loaded.studios(), loaded.floors()));
        }
        // Lifecycle caller waits; neither the actor nor the sync executor waits on retries.
        try {
            java.util.concurrent.CompletableFuture.allOf(watermark).get();
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted awaiting initial studio deltas", failure);
        } catch (java.util.concurrent.ExecutionException failure) {
            throw new IllegalStateException("Initial studio delta failed", failure.getCause());
        }
        synchronized (this) {
            buffered.forEach(worldRuntime::tell);
            buffered.clear();
            loading = false;
        }
        worldRuntime.awaitBootstrapApplied();
    }

    private synchronized void deliver(WorldCommand command) {
        if (loading) buffered.add(command);
        else worldRuntime.tell(command);
    }

    @Override
    public void changed(StudioEntry studio) {
        deliver(new WorldCommand.StudioChanged(studio));
    }

    @Override
    public void closed(String studioId) {
        deliver(new WorldCommand.StudioClosed(studioId));
    }

    @Override
    public void floorAdded(FloorId floor) {
        deliver(new WorldCommand.FloorAdded(floor));
    }

    @Override
    public void reload(StudioDirectory.Loaded loaded) {
        deliver(new WorldCommand.LoadDirectory(loaded.studios(), loaded.floors()));
    }
}
