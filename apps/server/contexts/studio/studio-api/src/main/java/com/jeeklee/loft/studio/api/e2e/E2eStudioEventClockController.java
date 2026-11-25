package com.jeeklee.loft.studio.api.e2e;

import com.jeeklee.loft.studio.application.port.StudioEventPusher;
import jakarta.servlet.http.HttpServletRequest;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** The admin route retains normal session/CSRF/current-admin authorization and also requires loopback. */
@com.jeeklee.loft.shared.support.security.annotation.RequireAuthority(
        com.jeeklee.loft.shared.support.security.enums.Authority.ADMIN)
@RestController
@Profile("e2e")
@RequiredArgsConstructor
public class E2eStudioEventClockController {
    private final E2eStudioEventClock e2eStudioEventClock;
    private final StudioEventPusher studioEventPusher;

    public record Control(long advanceMs, boolean reset) {}

    public record Time(Instant serverNow) {}

    @PostMapping("/api/admin/e2e/gathering-clock")
    public Time control(@RequestBody Control body, HttpServletRequest request) throws UnknownHostException {
        if (!InetAddress.getByName(request.getRemoteAddr()).isLoopbackAddress())
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        if (body.advanceMs() < 0 || (body.reset() && body.advanceMs() != 0))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        if (body.reset()) e2eStudioEventClock.reset();
        else e2eStudioEventClock.advance(body.advanceMs());
        // A time jump has the same query invalidation contract as a committed gathering mutation.
        studioEventPusher.changed();
        return new Time(e2eStudioEventClock.instant());
    }
}
