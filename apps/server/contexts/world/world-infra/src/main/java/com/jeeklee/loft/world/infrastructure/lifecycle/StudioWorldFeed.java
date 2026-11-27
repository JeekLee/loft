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
}
