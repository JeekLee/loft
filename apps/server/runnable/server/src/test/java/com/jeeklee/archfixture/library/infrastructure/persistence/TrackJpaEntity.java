package com.jeeklee.archfixture.library.infrastructure.persistence;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

@Entity
public class TrackJpaEntity {
    @Id
    private Long id = 0L;

    public Long getId() {
        return id;
    }
}
