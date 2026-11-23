package com.jeeklee.loft.bulletin.domain.model.notice;

import com.jeeklee.loft.bulletin.domain.model.common.AuthorId;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import java.time.Instant;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/** Bulletin announcement. Edits preserve creation time, so they never re-flag unread. */
@CheckReturnValue
public record Notice(
        NoticeId id,
        NoticeTitle title,
        NoticeBody body,
        boolean pinned,
        @Nullable AuthorId author,
        Instant createdAt,
        Instant updatedAt,
        @Nullable Long version) {
    public Notice {
        Objects.requireNonNull(id);
        Objects.requireNonNull(title);
        Objects.requireNonNull(body);
        Objects.requireNonNull(createdAt);
        Objects.requireNonNull(updatedAt);
    }

    public static Notice create(
            NoticeId id, NoticeTitle title, NoticeBody body, boolean pinned, AuthorId author, Instant now) {
        return new Notice(id, title, body, pinned, author, now, now, null);
    }

    public Notice edit(NoticeTitle title, NoticeBody body, boolean pinned, Instant now) {
        return new Notice(id, title, body, pinned, author, createdAt, now, version);
    }
}
