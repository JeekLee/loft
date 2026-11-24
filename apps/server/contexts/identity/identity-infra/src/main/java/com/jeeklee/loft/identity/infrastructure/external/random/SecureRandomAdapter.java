package com.jeeklee.loft.identity.infrastructure.external.random;

import com.jeeklee.loft.identity.application.port.RandomPort;
import java.security.SecureRandom;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** {@link RandomPort} over {@link SecureRandom} (thread-safe): tags and UUID random bits are not guessable. */
@Component
@RequiredArgsConstructor
class SecureRandomAdapter implements RandomPort {

    private final SecureRandom random = new SecureRandom();

    @Override
    public int nextInt(int bound) {
        return random.nextInt(bound);
    }

    @Override
    public long nextLong() {
        return random.nextLong();
    }
}
