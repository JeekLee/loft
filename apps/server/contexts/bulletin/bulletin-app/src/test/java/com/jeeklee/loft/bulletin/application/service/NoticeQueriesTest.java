package com.jeeklee.loft.bulletin.application.service;

import static org.assertj.core.api.Assertions.*;

import com.jeeklee.loft.bulletin.application.dao.NoticeDao;
import com.jeeklee.loft.bulletin.application.dto.NoticeView;
import com.jeeklee.loft.bulletin.domain.model.common.AuthorId;
import com.jeeklee.loft.bulletin.domain.model.notice.Notice;
import com.jeeklee.loft.bulletin.domain.model.notice.NoticeBody;
import com.jeeklee.loft.bulletin.domain.model.notice.NoticeId;
import com.jeeklee.loft.bulletin.domain.model.notice.NoticeTitle;
import com.jeeklee.loft.bulletin.domain.model.reader.NoticeReader;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class NoticeQueriesTest {
    private final AuthorId user = AuthorId.of(UUID.randomUUID());
    private final List<Notice> rows = new ArrayList<>();
    private @Nullable Instant seen;
    private final NoticeDao dao = new NoticeDao() {
        @Override
        public List<NoticeView> latest(int limit) {
            return rows.stream().limit(limit).map(NoticeView::of).toList();
        }

        @Override
        public List<NoticeView> all() {
            return rows.stream().map(NoticeView::of).toList();
        }

        @Override
        public NoticeReader reader(AuthorId user) {
            return new NoticeReader(user, seen);
        }

        @Override
        public boolean anyCreatedAfter(@Nullable Instant at) {
            return rows.stream().anyMatch(n -> at == null || n.createdAt().isAfter(at));
        }
    };
    private final NoticeQueries queries = new NoticeQueries(new NoticeQueriesTransactions(dao));
    private final Instant now = Instant.parse("2026-11-06T00:00:00Z");

    private Notice notice(Instant at) {
        return Notice.create(
                NoticeId.of(UUID.randomUUID()), NoticeTitle.of("공지"), NoticeBody.of("본문"), false, user, at);
    }

    @Test
    void neverSeenWithoutNoticesIsRead() {
        assertThat(queries.list(user).unread()).isFalse();
    }

    @Test
    void neverSeenWithNoticeIsUnread() {
        rows.add(notice(now));
        assertThat(queries.list(user).unread()).isTrue();
    }

    @Test
    void seenBeforeNewNoticeIsUnread() {
        seen = now;
        rows.add(notice(now.plusSeconds(1)));
        assertThat(queries.list(user).unread()).isTrue();
    }

    @Test
    void seenAfterOrAtCreationIsRead() {
        rows.add(notice(now));
        seen = now;
        assertThat(queries.list(user).unread()).isFalse();
        seen = now.plusSeconds(1);
        assertThat(queries.list(user).unread()).isFalse();
    }

    @Test
    void editAfterSeenStaysRead() {
        seen = now;
        rows.add(notice(now.minusSeconds(1)).edit(NoticeTitle.of("수정"), NoticeBody.of("수정"), true, now.plusSeconds(5)));
        assertThat(queries.list(user).unread()).isFalse();
    }

    @Test
    void unreadIncludesNoticesOutsideMemberPage() {
        seen = now;
        for (int i = 0; i < 50; i++) rows.add(notice(now.minusSeconds(1)));
        rows.add(notice(now.plusSeconds(1)));
        var list = queries.list(user);
        assertThat(list.notices()).hasSize(50);
        assertThat(list.unread()).isTrue();
    }
}
