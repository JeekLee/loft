package com.jeeklee.loft.upload.application.service;

import com.jeeklee.loft.upload.domain.model.upload.UploadId;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.UUID;
import java.util.random.RandomGenerator;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/** New {@link UploadId}s as UUID v7 (RFC 9562): 48-bit Unix millis from the clock, then random bits. */
@Component
public class UploadIdGenerator {

    private static final long VERSION_7 = 0x7000L;
    private static final long RAND_A_MASK = 0x0FFFL;
    private static final long VARIANT_RFC = 0x8000_0000_0000_0000L;
    private static final long RAND_B_MASK = 0x3FFF_FFFF_FFFF_FFFFL;

    private final Clock clock;
    private final RandomGenerator random;

    @Autowired
    public UploadIdGenerator(Clock clock) {
        this(clock, new SecureRandom());
    }

    public UploadIdGenerator(Clock clock, RandomGenerator random) {
        this.clock = clock;
        this.random = random;
    }

    /** A fresh cover token (16 lowercase hex digits) for a cover's never-reused object key. */
    public String nextCoverToken() {
        return String.format("%016x", random.nextLong());
    }

    public UploadId next() {
        long millis = clock.millis();
        long msb = (millis << 16) | VERSION_7 | (random.nextLong() & RAND_A_MASK);
        long lsb = VARIANT_RFC | (random.nextLong() & RAND_B_MASK);
        return UploadId.of(new UUID(msb, lsb));
    }
}
