package com.jeeklee.loft.api.realtime;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * World tunables the deployment may change ({@code loft.world.*}); the rest are {@code WorldSettings.defaults()}.
 *
 * @param capacity people in the building at once, presences in their grace included (R9: 50)
 * @param grace how long a disconnected presence stays away (10 min)
 * @param leaveGrace how long an intentional exit can silently resume (10 s)
 * @param resyncDepth messages queued for one socket before it counts as behind: its floor events are dropped and it
 *     gets a fresh snapshot once it has drained ({@link WorldOutbound}). 200 ≈ 10 s of 20 Hz position batches
 * @param closeDepth queued messages after which a socket that stays stalled is closed with 4500
 * @param mailboxCapacity commands waiting for the actor above which a client command is refused and its socket closed
 *     with 1013 (Ruling R34); the actor's own tick and periodic check are never refused ({@link WorldRuntime#offer})
 */
@ConfigurationProperties("loft.world")
public record WorldProperties(
        @DefaultValue("50") int capacity,
        @DefaultValue("10m") Duration grace,
        @DefaultValue("200") int resyncDepth,
        @DefaultValue("1000") int closeDepth,
        @DefaultValue("10000") int mailboxCapacity,
        @DefaultValue("10s") Duration leaveGrace) {}
