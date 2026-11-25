package com.jeeklee.loft.bulletin.domain.model.notice;

import com.jeeklee.loft.bulletin.domain.model.common.AuthorId;
import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import java.time.Instant;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

/** Bulletin announcement. Edits preserve creation time, so they never re-flag unread. */
@CheckReturnValue
public record Notice(
        @NonNull NoticeId id,
        @NonNull NoticeTitle title,
        @NonNull NoticeBody body,
        boolean pinned,
        @Nullable AuthorId author,
        @NonNull Instant createdAt,
        @NonNull Instant updatedAt,
        @Nullable Long version) {

    public static Notice create(
            NoticeId id, NoticeTitle title, NoticeBody body, boolean pinned, AuthorId author, Instant now) {
        return new Notice(id, title, body, pinned, author, now, now, null);
    }

    public Notice edit(NoticeTitle title, NoticeBody body, boolean pinned, Instant now) {
        return new Notice(id, title, body, pinned, author, createdAt, now, version);
    }
}
