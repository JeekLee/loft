package com.jeeklee.loft.bulletin.domain.model.reader;

import com.jeeklee.loft.bulletin.domain.model.common.AuthorId;
import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import java.time.Instant;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

/** One timestamp per user, null means never seen. */
@CheckReturnValue
public record NoticeReader(
        @NonNull AuthorId userId, @Nullable Instant lastSeenAt) {
    public NoticeReader seen(Instant now) {
        return new NoticeReader(userId, now);
    }

    public boolean unread(Instant createdAt) {
        return lastSeenAt == null || createdAt.isAfter(lastSeenAt);
    }
}
