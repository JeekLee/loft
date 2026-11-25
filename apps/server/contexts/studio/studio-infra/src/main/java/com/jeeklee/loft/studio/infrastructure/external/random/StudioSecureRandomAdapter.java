package com.jeeklee.loft.studio.infrastructure.external.random;

import com.jeeklee.loft.studio.application.port.StudioRandomPort;
import java.security.SecureRandom;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** {@link StudioRandomPort} over {@link SecureRandom} (thread-safe). */
@Component
@RequiredArgsConstructor
class StudioSecureRandomAdapter implements StudioRandomPort {

    private final SecureRandom secureRandom = new SecureRandom();

    @Override
    public long nextLong() {
        return secureRandom.nextLong();
    }
}
