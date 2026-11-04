package com.jeeklee.archfixture.upload.infrastructure.persistence;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

@Entity
public class UploadJpaEntity {
    @Id
    private Long id = 0L;

    public Long getId() {
        return id;
    }
}
