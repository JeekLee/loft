package com.jeeklee.loft.track.application.service;

import com.jeeklee.loft.track.domain.model.track.TrackId;
import java.time.Clock;
import java.util.UUID;
import java.util.random.RandomGenerator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** New {@link TrackId}s as UUID v7 (RFC 9562): 48-bit Unix millis from the clock, then random bits. */
@Service
@RequiredArgsConstructor
public class TrackIdGenerator {

    private static final long VERSION_7 = 0x7000L;
    private static final long RAND_A_MASK = 0x0FFFL;
    private static final long VARIANT_RFC = 0x8000_0000_0000_0000L;
    private static final long RAND_B_MASK = 0x3FFF_FFFF_FFFF_FFFFL;

    private final Clock clock;

    @org.springframework.beans.factory.annotation.Qualifier("trackIdGeneratorRandom")
    private final RandomGenerator randomGenerator;

    /** A fresh cover token (16 lowercase hex digits) for a cover's never-reused object key. */
    public String nextCoverToken() {
        return String.format("%016x", randomGenerator.nextLong());
    }

    public TrackId next() {
        long millis = clock.millis();
        long msb = (millis << 16) | VERSION_7 | (randomGenerator.nextLong() & RAND_A_MASK);
        long lsb = VARIANT_RFC | (randomGenerator.nextLong() & RAND_B_MASK);
        return TrackId.of(new UUID(msb, lsb));
    }
}
