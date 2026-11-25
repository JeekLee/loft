package com.jeeklee.loft.world.infrastructure.external.studio;

import com.jeeklee.loft.studio.application.service.StudioBanService;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import com.jeeklee.loft.world.application.port.StudioBans;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import java.time.Instant;
import java.util.concurrent.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class StudioBanAdapter implements StudioBans, AutoCloseable {
    private static final System.Logger LOG = System.getLogger(StudioBanAdapter.class.getName());
    private final StudioBanService studioBanService;
    private final ExecutorService executorService = new ThreadPoolExecutor(
            2,
            2,
            0,
            TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(32),
            r -> {
                Thread t = new Thread(r, "studio-bans");
                t.setDaemon(true);
                return t;
            },
            new ThreadPoolExecutor.AbortPolicy());

    public CompletionStage<Instant> ban(String studioId, ParticipantId target, int minutes) {
        try {
            return CompletableFuture.supplyAsync(
                            () -> studioBanService.ban(new StudioId(studioId), new MemberId(target.value()), minutes),
                            executorService)
                    .whenComplete((until, failure) -> {
                        if (failure != null) logFailure(studioId, target, failure);
                    });
        } catch (RejectedExecutionException e) {
            logFailure(studioId, target, e);
            return CompletableFuture.failedFuture(e);
        }
    }

    private static void logFailure(String studioId, ParticipantId target, Throwable failure) {
        LOG.log(
                System.Logger.Level.WARNING,
                "Studio ban persistence failed studioId=" + studioId + " targetId=" + target.value(),
                failure);
    }

    @Override
    public void close() {
        executorService.shutdownNow();
    }
}
