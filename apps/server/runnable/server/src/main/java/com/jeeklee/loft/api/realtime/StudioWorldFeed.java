package com.jeeklee.loft.api.realtime;

import com.jeeklee.loft.api.config.FeatureProperties;
import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.application.port.StudioDirectory;
import com.jeeklee.loft.world.application.port.StudioFeed;
import com.jeeklee.loft.world.application.port.StudioNotice;
import com.jeeklee.loft.world.domain.model.FloorId;
import com.jeeklee.loft.world.domain.model.ParticipantId;
import com.jeeklee.loft.world.domain.model.StudioEntry;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

/**
 * The studio directory into the world actor (M4 S5). At start, before the web server opens, the whole directory is
 * read and told as {@code LoadDirectory}: the allocation floors (floor 2 always exists, R2) and the studios. Then
 * {@code world-infra}'s relay calls this {@link StudioFeed} for each committed studio change, in order.
 *
 * <p><b>{@code loft.features.studios} (rule 11, Ruling R18).</b> Off: floors still come from the directory (floor 2
 * looks exactly as before), but no studio enters the world, so every door stays EMPTY, and no notice is pushed. On:
 * studios, their changes and live {@code StudioNotice}s to every open socket of the user.
 */
@Slf4j
@Component
public class StudioWorldFeed implements StudioFeed, SmartLifecycle {

    private final WorldRuntime world;
    private final StudioDirectory directory;
    private final boolean studios;
    private volatile boolean running;

    public StudioWorldFeed(WorldRuntime world, StudioDirectory directory, FeatureProperties features) {
        this.world = world;
        this.directory = directory;
        this.studios = features.studios();
    }

    @Override
    public void changed(StudioEntry studio) {
        if (studios) {
            world.tell(new WorldCommand.StudioChanged(studio));
        }
    }

    @Override
    public void closed(String studioId) {
        if (studios) {
            world.tell(new WorldCommand.StudioClosed(studioId));
        }
    }

    @Override
    public void floorAdded(FloorId floor) {
        world.tell(new WorldCommand.FloorAdded(floor));
    }

    @Override
    public void notice(ParticipantId participant, StudioNotice notice) {
        if (studios) {
            int sockets = world.outbound().toUser(participant, world.messages().notice(notice));
            log.debug("Studio notice {} pushed to {} socket(s)", notice.noticeId(), sockets);
        }
    }

    @Override
    public void reload(StudioDirectory.Loaded loaded) {
        world.tell(new WorldCommand.LoadDirectory(studios ? loaded.studios() : List.of(), loaded.floors()));
    }

    /**
     * Reads the directory (a failure stops the server from starting: the world would miss its floors).
     *
     * <p><b>Startup invariant (S5 M4): no studio change commits before phase -2048.</b> Studio changes come only
     * from HTTP requests (users, admins), and the web server opens at phase -2048, after this read and after the
     * relay's listeners exist. So nothing can commit between this read and the relay seeing its event. A bean that
     * commits a studio change during startup would break this: its change could be missed until the relay's periodic
     * reconcile ({@code StudioEventRelay.RECONCILE_EVERY}) reloads the directory.
     */
    @Override
    public synchronized void start() {
        if (running) {
            return;
        }
        StudioDirectory.Loaded loaded = directory.load();
        reload(loaded);
        log.info(
                "Studio directory loaded: floors {}, {} studio(s){}",
                loaded.floors().stream().map(FloorId::value).toList(),
                loaded.studios().size(),
                studios ? "" : " (loft.features.studios off: none shown)");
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
