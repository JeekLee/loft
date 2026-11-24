package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.studio.application.dto.StudioEventCommand;
import com.jeeklee.loft.studio.domain.model.event.StudioEvent;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

/** Synchronous fan-out after the independent owner-create transaction has committed. */
@Service
public class StudioEventCreation {
    private static final System.Logger LOG = System.getLogger(StudioEventCreation.class.getName());
    private final StudioEventService service;
    private final StudioEventFanout fanout;

    public StudioEventCreation(StudioEventService service, StudioEventFanout fanout) {
        this.service = service;
        this.fanout = fanout;
    }

    @Transactional(propagation = Propagation.NEVER)
    public StudioEvent create(UUID actor, String key, boolean admin, StudioEventCommand command) {
        var result = service.createResult(actor, key, admin, command);
        var gathering = result.gathering();
        if (!result.fresh() || admin || !gathering.notifyFriends()) return gathering;
        try {
            return fanout.deliver(gathering);
        } catch (RuntimeException e) {
            LOG.log(
                    System.Logger.Level.WARNING,
                    "Gathering committed but invitation fan-out failed; count stays zero",
                    e);
            return gathering;
        }
    }
}
