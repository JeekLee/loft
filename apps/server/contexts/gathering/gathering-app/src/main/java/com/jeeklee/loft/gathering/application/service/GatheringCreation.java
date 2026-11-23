package com.jeeklee.loft.gathering.application.service;

import com.jeeklee.loft.gathering.domain.model.gathering.StudioGathering;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

/** Synchronous fan-out after the independent owner-create transaction has committed. */
@Service
public class GatheringCreation {
    private static final System.Logger LOG = System.getLogger(GatheringCreation.class.getName());
    private final GatheringService service;
    private final GatheringFanout fanout;

    public GatheringCreation(GatheringService service, GatheringFanout fanout) {
        this.service = service;
        this.fanout = fanout;
    }

    @Transactional(propagation = Propagation.NEVER)
    public StudioGathering create(UUID actor, String key, boolean admin, GatheringCommand command) {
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
