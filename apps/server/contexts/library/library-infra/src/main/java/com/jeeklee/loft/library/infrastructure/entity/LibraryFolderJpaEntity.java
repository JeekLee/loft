package com.jeeklee.loft.library.infrastructure.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "library_folder")
public class LibraryFolderJpaEntity {
    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "owner_id", nullable = false, length = 36)
    private String ownerId;

    @Column(name = "parent_id", nullable = true)
    private @Nullable UUID parentId;

    @Column(name = "name", nullable = false, length = 80)
    private String name;

    @Column(name = "depth", nullable = false)
    private int depth;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @SuppressWarnings("NullAway.Init")
    protected LibraryFolderJpaEntity() {}

    public LibraryFolderJpaEntity(
            UUID id, String ownerId, @Nullable UUID parentId, String name, int depth, Instant createdAt) {
        this.id = id;
        this.ownerId = ownerId;
        this.parentId = parentId;
        this.name = name;
        this.depth = depth;
        this.createdAt = createdAt;
    }

    public UUID id() {
        return id;
    }

    public String ownerId() {
        return ownerId;
    }

    public @Nullable UUID parentId() {
        return parentId;
    }

    public String name() {
        return name;
    }

    public int depth() {
        return depth;
    }

    public Instant createdAt() {
        return createdAt;
    }
}
