package com.jeeklee.loft.world.application.service;

import com.jeeklee.loft.world.application.dto.WorldStage;
import com.jeeklee.loft.world.application.event.StageFact;
import com.jeeklee.loft.world.application.port.StageIntegrationEvents;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Called only after an actor-accepted transition; the port only enqueues bounded work. */
@Service
@RequiredArgsConstructor
public class WorldStageFacts {
    private final StageIntegrationEvents stageIntegrationEvents;
    private final String worldEpoch = UUID.randomUUID().toString();
    private final AtomicLong version = new AtomicLong();

    public void changed(WorldStage stage) {
        String name = switch (stage.kind()) {
            case "BEGAN" -> "world.stage-began";
            case "ENDED" -> "world.stage-ended";
            default -> throw new IllegalArgumentException("Unknown world stage kind");
        };
        stageIntegrationEvents.publishBestEffort(
                name,
                new StageFact(
                        stage.studioId(),
                        stage.itemId(),
                        stage.performer(),
                        version.incrementAndGet(),
                        worldEpoch,
                        stage.kind().equals("ENDED") ? "STAGE_REMOVED" : "ACCEPTED"));
    }
}
