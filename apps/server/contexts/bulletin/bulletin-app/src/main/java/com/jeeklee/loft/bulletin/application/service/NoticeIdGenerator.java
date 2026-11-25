package com.jeeklee.loft.bulletin.application.service;

import com.jeeklee.loft.bulletin.domain.model.notice.NoticeId;
import java.time.Clock;
import java.util.UUID;
import java.util.random.RandomGenerator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** New {@link NoticeId}s as UUID v7 (RFC 9562): 48-bit Unix millis from the clock, then random bits. */
@Service
@RequiredArgsConstructor
public class NoticeIdGenerator {

    private static final long VERSION_7 = 0x7000L;
    private static final long RAND_A_MASK = 0x0FFFL;
    private static final long VARIANT_RFC = 0x8000_0000_0000_0000L;
    private static final long RAND_B_MASK = 0x3FFF_FFFF_FFFF_FFFFL;

    private final Clock clock;

    @org.springframework.beans.factory.annotation.Qualifier("noticeIdGeneratorRandom")
    private final RandomGenerator randomGenerator;

    public NoticeId next() {
        long millis = clock.millis();
        long msb = (millis << 16) | VERSION_7 | (randomGenerator.nextLong() & RAND_A_MASK);
        long lsb = VARIANT_RFC | (randomGenerator.nextLong() & RAND_B_MASK);
        return NoticeId.of(new UUID(msb, lsb));
    }
}
