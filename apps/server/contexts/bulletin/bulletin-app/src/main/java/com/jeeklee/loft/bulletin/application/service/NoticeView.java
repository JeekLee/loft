package com.jeeklee.loft.bulletin.application.service;

import com.jeeklee.loft.bulletin.domain.model.common.AuthorId;
import com.jeeklee.loft.bulletin.domain.model.notice.Notice;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

public record NoticeView(
        String id,
        String title,
        String body,
        boolean pinned,
        @Nullable AuthorId author,
        Instant createdAt,
        Instant updatedAt) {
    public static NoticeView of(Notice n) {
        return new NoticeView(
                n.id().value(),
                n.title().value(),
                n.body().value(),
                n.pinned(),
                n.author(),
                n.createdAt(),
                n.updatedAt());
    }
}
