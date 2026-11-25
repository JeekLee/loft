package com.jeeklee.loft.identity.application.service;

import com.jeeklee.loft.identity.application.port.RandomPort;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import java.time.Clock;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** New {@link UserId}s as UUID v7 (RFC 9562): 48-bit Unix millis from the clock, then random bits. */
@Service
@RequiredArgsConstructor
public class UserIdGenerator {

    private static final long VERSION_7 = 0x7000L;
    private static final long RAND_A_MASK = 0x0FFFL;
    private static final long VARIANT_RFC = 0x8000_0000_0000_0000L;
    private static final long RAND_B_MASK = 0x3FFF_FFFF_FFFF_FFFFL;

    private final Clock clock;
    private final RandomPort randomPort;

    public UserId next() {
        long millis = clock.millis();
        long msb = (millis << 16) | VERSION_7 | (randomPort.nextLong() & RAND_A_MASK);
        long lsb = VARIANT_RFC | (randomPort.nextLong() & RAND_B_MASK);
        return new UserId(new UUID(msb, lsb).toString());
    }
}
