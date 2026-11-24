package com.jeeklee.loft.bulletin.infrastructure.mapper;

import com.jeeklee.loft.bulletin.domain.model.common.AuthorId;
import com.jeeklee.loft.bulletin.domain.model.notice.Notice;
import com.jeeklee.loft.bulletin.domain.model.notice.NoticeBody;
import com.jeeklee.loft.bulletin.domain.model.notice.NoticeId;
import com.jeeklee.loft.bulletin.domain.model.notice.NoticeTitle;
import com.jeeklee.loft.bulletin.infrastructure.entity.NoticeJpaEntity;

public final class NoticeEntityMapper {
    private NoticeEntityMapper() {}

    public static NoticeJpaEntity toEntity(Notice n) {
        var author = n.author();
        return new NoticeJpaEntity(
                n.id().value(),
                n.title().value(),
                n.body().value(),
                n.pinned(),
                author == null ? null : author.value(),
                n.createdAt(),
                n.updatedAt(),
                n.version());
    }

    public static Notice toDomain(NoticeJpaEntity e) {
        String author = e.authorId();
        return new Notice(
                new NoticeId(e.id()),
                new NoticeTitle(e.title()),
                new NoticeBody(e.body()),
                e.pinned(),
                author == null ? null : new AuthorId(author),
                e.createdAt(),
                e.updatedAt(),
                e.version());
    }
}
