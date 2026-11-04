package dev.jeeklee.loft.archfixture.studio.domain;

import org.springframework.stereotype.Service;

/** Allowed: a stateless domain service may carry {@code @Service}. */
@Service
public class StudioPolicy {
    public boolean canLock(StudioId studioId) {
        return studioId.value() > 0;
    }
}
