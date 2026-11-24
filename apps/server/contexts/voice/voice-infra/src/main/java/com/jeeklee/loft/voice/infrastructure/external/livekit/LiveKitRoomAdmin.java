package com.jeeklee.loft.voice.infrastructure.external.livekit;

import com.jeeklee.loft.voice.application.port.VoiceRoomAdmin;
import com.jeeklee.loft.voice.domain.model.room.VoiceRoom;
import io.livekit.server.RoomServiceClient;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import lombok.extern.slf4j.Slf4j;

/**
 * LiveKit's RoomService, off the caller's thread (Review Focus 4): the request or event thread only hands the call to
 * {@code executor}; the HTTP call, its failures and its timeouts happen there. Outcomes are counted as {@value
 * #METRIC}{@code {call=removeParticipant, outcome=removed|absent|failed}}. Logs never carry the API key or secret
 * (the SDK's HTTP logging is off).
 */
@Slf4j
public class LiveKitRoomAdmin implements VoiceRoomAdmin {

    public static final String METRIC = "loft.voice.livekit.calls";

    /** The one RoomService call voice makes; returns the HTTP status. */
    @FunctionalInterface
    public interface RoomApi {
        int removeParticipant(String room, String identity) throws Exception;

        /** Over the SDK's client (Twirp over HTTP). */
        static RoomApi of(RoomServiceClient client) {
            return (room, identity) ->
                    client.removeParticipant(room, identity).execute().code();
        }
    }

    private final RoomApi api;
    private final Executor executor;
    private final Counter removed;
    private final Counter absent;
    private final Counter failed;

    public LiveKitRoomAdmin(RoomApi api, Executor executor, MeterRegistry meters) {
        this.api = api;
        this.executor = executor;
        this.removed = counter(meters, "removed");
        this.absent = counter(meters, "absent");
        this.failed = counter(meters, "failed");
    }

    @Override
    public void removeParticipantAsync(VoiceRoom room, String identity) {
        try {
            executor.execute(() -> remove(room, identity));
        } catch (RejectedExecutionException e) {
            failed.increment();
            log.warn(
                    "LiveKit removeParticipant not started (executor closed): room={} identity={}",
                    room.name(),
                    identity);
        }
    }

    private void remove(VoiceRoom room, String identity) {
        try {
            int status = api.removeParticipant(room.name(), identity);
            if (status >= 200 && status < 300) {
                removed.increment();
                log.info("LiveKit participant removed: room={} identity={}", room.name(), identity);
            } else if (status == 404) {
                // Twirp not_found: not connected to the room (the usual case for a deleted account).
                absent.increment();
            } else {
                failed.increment();
                log.warn(
                        "LiveKit removeParticipant failed: room={} identity={} status={}",
                        room.name(),
                        identity,
                        status);
            }
        } catch (Exception e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            failed.increment();
            log.warn(
                    "LiveKit removeParticipant failed: room={} identity={} error={}",
                    room.name(),
                    identity,
                    e.getClass().getSimpleName());
        }
    }

    private static Counter counter(MeterRegistry meters, String outcome) {
        return Counter.builder(METRIC)
                .description("LiveKit server API calls by outcome")
                .tag("call", "removeParticipant")
                .tag("outcome", outcome)
                .register(meters);
    }
}
