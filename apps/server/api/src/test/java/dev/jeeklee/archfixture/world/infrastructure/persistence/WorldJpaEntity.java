package dev.jeeklee.archfixture.world.infrastructure.persistence;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

/** Violation: world has a JPA entity but no WorldPersistenceConfig, so Boot's default scan never finds it. */
@Entity
public class WorldJpaEntity {
    @Id
    private Long id = 0L;

    public Long getId() {
        return id;
    }
}
