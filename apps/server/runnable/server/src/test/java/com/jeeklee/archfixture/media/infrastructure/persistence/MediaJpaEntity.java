package com.jeeklee.archfixture.media.infrastructure.persistence;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

@Entity
public class MediaJpaEntity {
    @Id
    private Long id = 0L;

    public Long getId() {
        return id;
    }
}
