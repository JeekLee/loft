package com.jeeklee.loft.voice.infrastructure.external.livekit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.jeeklee.loft.voice.domain.model.room.VoiceRoom;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/** Removal never blocks or throws into the caller; every outcome is counted (Review Focus 4). */
class LiveKitRoomAdminTest {

    static final VoiceRoom ROOM = new VoiceRoom("loft-loft");
    static final String LUNA = "01890a5d-ac96-774b-bcce-b302099a8057";

    final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    final List<String> calls = new ArrayList<>();

    @Test
    void removesTheParticipantAndCountsIt() {
        admin(sameThread(), (room, identity) -> {
                    calls.add(room + "|" + identity);
                    return 200;
                })
                .removeParticipantAsync(ROOM, LUNA);

        assertThat(calls).containsExactly("loft-loft|" + LUNA);
        assertThat(count("removed")).isEqualTo(1);
    }

    @Test
    void aParticipantWhoIsNotInTheRoomIsNotAFailure() {
        admin(sameThread(), (room, identity) -> 404).removeParticipantAsync(ROOM, LUNA);

        assertThat(count("absent")).isEqualTo(1);
        assertThat(count("failed")).isZero();
    }

    @Test
    void anErrorStatusIsCountedNotThrown() {
        assertThatCode(() -> admin(sameThread(), (room, identity) -> 503).removeParticipantAsync(ROOM, LUNA))
                .doesNotThrowAnyException();

        assertThat(count("failed")).isEqualTo(1);
    }

    @Test
    void anUnreachableLiveKitIsCountedNotThrown() {
        assertThatCode(() -> admin(sameThread(), (room, identity) -> {
                            throw new IOException("connection refused");
                        })
                        .removeParticipantAsync(ROOM, LUNA))
                .doesNotThrowAnyException();

        assertThat(count("failed")).isEqualTo(1);
    }

    @Test
    void aHangingLiveKitDoesNotBlockTheCaller() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(1);
        ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
        try {
            LiveKitRoomAdmin admin = admin(executor, (room, identity) -> {
                try {
                    release.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                done.countDown();
                return 200;
            });

            long started = System.nanoTime();
            admin.removeParticipantAsync(ROOM, LUNA);
            assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(1));
            assertThat(count("removed")).isZero();

            release.countDown();
            assertThat(done.await(5, TimeUnit.SECONDS)).isTrue();
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void aClosedExecutorIsCountedNotThrown() {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        executor.shutdown();

        assertThatCode(() -> admin(executor, (room, identity) -> 200).removeParticipantAsync(ROOM, LUNA))
                .doesNotThrowAnyException();
        assertThat(count("failed")).isEqualTo(1);
    }

    private LiveKitRoomAdmin admin(java.util.concurrent.Executor executor, LiveKitRoomAdmin.RoomApi api) {
        return new LiveKitRoomAdmin(
                api,
                executor,
                LiveKitRoomAdmin.counter(meters, "removed"),
                LiveKitRoomAdmin.counter(meters, "absent"),
                LiveKitRoomAdmin.counter(meters, "failed"));
    }

    private static java.util.concurrent.Executor sameThread() {
        return Runnable::run;
    }

    private double count(String outcome) {
        var counter = meters.find(LiveKitRoomAdmin.METRIC)
                .tag("call", "removeParticipant")
                .tag("outcome", outcome)
                .counter();
        return counter == null ? 0 : counter.count();
    }
}
