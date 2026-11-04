package dev.jeeklee.archfixture.playback.infrastructure;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

/** Violation: a JPA entity outside playback.infrastructure.persistence, where the BC's config does not scan. */
@Entity
public class QueueJpaRow {
    @Id
    private Long id = 0L;

    public Long getId() {
        return id;
    }
}
