package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.studio.application.port.StudioRandomPort;
import com.jeeklee.loft.studio.domain.model.application.ApplicationId;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import java.time.Clock;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** New studio and application ids as UUID v7 (RFC 9562): 48-bit Unix millis, then random bits. */
@Service
@RequiredArgsConstructor
public class StudioIdGenerator {

    private static final long VERSION_7 = 0x7000L;
    private static final long RAND_A_MASK = 0x0FFFL;
    private static final long VARIANT_RFC = 0x8000_0000_0000_0000L;
    private static final long RAND_B_MASK = 0x3FFF_FFFF_FFFF_FFFFL;

    private final Clock clock;
    private final StudioRandomPort studioRandomPort;

    public StudioId nextStudioId() {
        return new StudioId(next());
    }

    public ApplicationId nextApplicationId() {
        return new ApplicationId(next());
    }

    private String next() {
        long millis = clock.millis();
        long msb = (millis << 16) | VERSION_7 | (studioRandomPort.nextLong() & RAND_A_MASK);
        long lsb = VARIANT_RFC | (studioRandomPort.nextLong() & RAND_B_MASK);
        return new UUID(msb, lsb).toString();
    }
}
