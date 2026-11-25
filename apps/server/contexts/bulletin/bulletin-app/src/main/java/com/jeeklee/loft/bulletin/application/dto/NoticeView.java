package com.jeeklee.loft.bulletin.application.dto;

import com.jeeklee.loft.bulletin.domain.model.notice.Notice;
import java.time.Instant;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

public record NoticeView(
        @NonNull String id,
        @NonNull String title,
        @NonNull String body,
        boolean pinned,
        @Nullable String author,
        @NonNull Instant createdAt,
        @NonNull Instant updatedAt) {
    public static NoticeView of(Notice n) {
        return new NoticeView(
                n.id().value(),
                n.title().value(),
                n.body().value(),
                n.pinned(),
                n.author() == null ? null : n.author().value(),
                n.createdAt(),
                n.updatedAt());
    }
}
