package com.jeeklee.loft.archfixture.studio.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

/** Violation: JPA annotations on a domain model class. */
@Entity
public class StudioEntity {
    @Id
    private Long id = 0L;

    public Long getId() {
        return id;
    }
}
