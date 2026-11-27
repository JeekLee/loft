// Snapshot of c7994b80, reused from the independent re-review evidence; production method bodies retained.
package com.jeeklee.loft.world.infrastructure.listener;

import com.jeeklee.loft.world.application.dto.WorldCommand;
import com.jeeklee.loft.world.application.port.StudioDirectory;
import com.jeeklee.loft.world.application.port.StudioFeed;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.studio.StudioEntry;
import com.jeeklee.loft.world.infrastructure.runtime.WorldRuntime;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.SmartLifecycle;

/**
 * The studio directory into the world actor (M4 S5). At start, before the web server opens, the whole directory is
 * read and told as {@code LoadDirectory}: the allocation floors (floor 2 always exists, R2) and the studios. Then
 * {@code world-infra}'s relay calls this {@link StudioFeed} for each committed studio change, in order.
 *
 */
@Slf4j
@RequiredArgsConstructor
public class BaseStudioWorldFeedReviewFixture implements StudioFeed, SmartLifecycle {

    private final WorldRuntime worldRuntime;
    private final StudioDirectory studioDirectory;
    private volatile boolean running;

    @Override
    public void changed(StudioEntry studio) {
        worldRuntime.tell(new WorldCommand.StudioChanged(studio));
    }

    @Override
    public void closed(String studioId) {
        worldRuntime.tell(new WorldCommand.StudioClosed(studioId));
    }

    @Override
    public void floorAdded(FloorId floor) {
        worldRuntime.tell(new WorldCommand.FloorAdded(floor));
    }

    @Override
    public void reload(StudioDirectory.Loaded loaded) {
        worldRuntime.tell(new WorldCommand.LoadDirectory(loaded.studios(), loaded.floors()));
    }

    /**
     * Reads the directory (a failure stops the server from starting: the world would miss its floors).
     *
     * <p><b>Startup invariant (S5 M4): no studio change commits before phase -2048.</b> Studio changes come only
     * from HTTP requests (users, admins), and the web server opens at phase -2048, after this read and after the
     * relay's listeners exist. So nothing can commit between this read and the relay seeing its event. A bean that
     * commits a studio change during startup would break this: its change could be missed until the relay's periodic
     * reconcile ({@code BaseStudioEventRelayReviewFixture.RECONCILE_EVERY}) reloads the directory.
     */
    @Override
    public synchronized void start() {
        if (running) {
            return;
        }
        StudioDirectory.Loaded loaded = studioDirectory.load();
        reload(loaded);
        log.info(
                "Studio directory loaded: floors {}, {} studio(s)",
                loaded.floors().stream().map(FloorId::value).toList(),
                loaded.studios().size());
        running = true;
    }

    @Override
    public synchronized void stop() {
        running = false;
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    /** After the world starts ({@link WorldRuntime#getPhase}) and before the web server (-2048) opens sockets. */
    @Override
    public int getPhase() {
        return SmartLifecycle.DEFAULT_PHASE - 4000;
    }
}
