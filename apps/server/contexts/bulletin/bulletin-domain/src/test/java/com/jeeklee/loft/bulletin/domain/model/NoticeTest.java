package com.jeeklee.loft.bulletin.domain.model;

import com.jeeklee.loft.bulletin.domain.model.common.AuthorId;
import com.jeeklee.loft.bulletin.domain.model.notice.Notice;
import com.jeeklee.loft.bulletin.domain.model.notice.NoticeBody;
import com.jeeklee.loft.bulletin.domain.model.notice.NoticeId;
import com.jeeklee.loft.bulletin.domain.model.notice.NoticeTitle;
import com.jeeklee.loft.bulletin.domain.model.reader.NoticeReader;

import static org.assertj.core.api.Assertions.*;

import com.jeeklee.loft.shared.exception.BadRequestException;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class NoticeTest {
    @Test
    void titleTrimsAndCountsCodePoints() {
        assertThat(NoticeTitle.of("  한😀  ").value()).isEqualTo("한😀");
        assertThat(NoticeTitle.of("😀".repeat(60)).value()).hasSize(120);
        for (String raw : new String[] {" ", "가".repeat(61), "😀".repeat(61)})
            assertThatThrownBy(() -> NoticeTitle.of(raw))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("title");
    }

    @Test
    void bodyNormalizesLineBreaksAndTrims() {
        assertThat(NoticeBody.of("  첫줄\r\n둘째\r셋째\n끝  ").value()).isEqualTo("첫줄\n둘째\n셋째\n끝");
        assertThat(NoticeBody.of("😀".repeat(2000)).value()).hasSize(4000);
        for (String raw : new String[] {"\r\n ", "가".repeat(2001), "😀".repeat(2001)})
            assertThatThrownBy(() -> NoticeBody.of(raw))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("body");
    }

    @Test
    void editsKeepCreationTimeAndAuthor() {
        Instant now = Instant.parse("2026-11-06T00:00:00Z");
        AuthorId author = AuthorId.of(UUID.randomUUID());
        Notice original = Notice.create(
                NoticeId.of(UUID.randomUUID()), NoticeTitle.of("제목"), NoticeBody.of("본문"), false, author, now);
        Notice edited = original.edit(NoticeTitle.of("새 제목"), NoticeBody.of("새 본문"), true, now.plusSeconds(5));
        assertThat(edited.createdAt()).isEqualTo(now);
        assertThat(edited.updatedAt()).isEqualTo(now.plusSeconds(5));
        assertThat(edited.author()).isEqualTo(author);
        assertThat(original.pinned()).isFalse();
    }

    @Test
    void readerUsesStrictCreationTime() {
        Instant now = Instant.parse("2026-11-06T00:00:00Z");
        NoticeReader reader = new NoticeReader(AuthorId.of(UUID.randomUUID()), null);
        assertThat(reader.unread(now)).isTrue();
        reader = reader.seen(now);
        assertThat(reader.unread(now.minusSeconds(1))).isFalse();
        assertThat(reader.unread(now)).isFalse();
        assertThat(reader.unread(now.plusSeconds(1))).isTrue();
    }
}
