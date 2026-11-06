package com.jeeklee.loft.bulletin.infrastructure.persistence;

import com.jeeklee.loft.bulletin.domain.model.AuthorId;
import com.jeeklee.loft.bulletin.domain.model.Notice;
import com.jeeklee.loft.bulletin.domain.model.NoticeBody;
import com.jeeklee.loft.bulletin.domain.model.NoticeId;
import com.jeeklee.loft.bulletin.domain.model.NoticeTitle;

final class NoticeEntityMapper {
    private NoticeEntityMapper() {}

    static NoticeJpaEntity toEntity(Notice n) {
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

    static Notice toDomain(NoticeJpaEntity e) {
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
