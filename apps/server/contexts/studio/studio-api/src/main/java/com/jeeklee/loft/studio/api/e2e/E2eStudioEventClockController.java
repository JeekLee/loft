package com.jeeklee.loft.studio.api.e2e;

import com.jeeklee.loft.studio.application.port.StudioEventPusher;
import jakarta.servlet.http.HttpServletRequest;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Instant;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** The admin route retains normal session/CSRF/current-admin authorization and also requires loopback. */
@RestController
@Profile("e2e")
@ConditionalOnProperty(name = "loft.features.studio-events", havingValue = "true")
public final class E2eStudioEventClockController {
    private final E2eStudioEventClock clock;
    private final StudioEventPusher pusher;

    public E2eStudioEventClockController(E2eStudioEventClock clock, StudioEventPusher pusher) {
        this.clock = clock;
        this.pusher = pusher;
    }

    public record Control(long advanceMs, boolean reset) {}

    public record Time(Instant serverNow) {}

    @PostMapping("/api/admin/e2e/gathering-clock")
    public Time control(@RequestBody Control body, HttpServletRequest request) throws UnknownHostException {
        if (!InetAddress.getByName(request.getRemoteAddr()).isLoopbackAddress())
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        if (body.advanceMs() < 0 || (body.reset() && body.advanceMs() != 0))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        if (body.reset()) clock.reset();
        else clock.advance(body.advanceMs());
        // A time jump has the same query invalidation contract as a committed gathering mutation.
        pusher.changed();
        return new Time(clock.instant());
    }
}
