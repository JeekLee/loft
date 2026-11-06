package com.jeeklee.loft.world.infrastructure.studio;

import com.jeeklee.loft.studio.application.service.StudioBanService;
import com.jeeklee.loft.studio.domain.model.MemberId;
import com.jeeklee.loft.studio.domain.model.StudioId;
import com.jeeklee.loft.world.application.port.StudioBans;
import com.jeeklee.loft.world.domain.model.ParticipantId;
import java.time.Instant;
import java.util.concurrent.*;
import org.springframework.stereotype.Component;

@Component
public class StudioBanAdapter implements StudioBans, AutoCloseable {
    private final StudioBanService service;
    private final ExecutorService executor = new ThreadPoolExecutor(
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

    public StudioBanAdapter(StudioBanService service) {
        this.service = service;
    }

    public CompletionStage<Instant> ban(String studioId, ParticipantId target, int minutes) {
        try {
            return CompletableFuture.supplyAsync(
                    () -> service.ban(new StudioId(studioId), new MemberId(target.value()), minutes), executor);
        } catch (RejectedExecutionException e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    @Override
    public void close() {
        executor.shutdownNow();
    }
}
