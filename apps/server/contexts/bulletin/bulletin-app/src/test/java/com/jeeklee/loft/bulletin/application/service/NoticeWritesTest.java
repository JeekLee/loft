package com.jeeklee.loft.bulletin.application.service;

import static org.assertj.core.api.Assertions.*;

import com.jeeklee.loft.bulletin.application.port.BulletinMembers;
import com.jeeklee.loft.bulletin.application.repository.NoticeReaderRepository;
import com.jeeklee.loft.bulletin.application.repository.NoticeRepository;
import com.jeeklee.loft.bulletin.domain.model.common.AuthorId;
import com.jeeklee.loft.bulletin.domain.model.notice.Notice;
import com.jeeklee.loft.bulletin.domain.model.notice.NoticeId;
import com.jeeklee.loft.bulletin.domain.model.reader.NoticeReader;
import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ForbiddenException;
import com.jeeklee.loft.shared.exception.NotFoundException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class NoticeWritesTest {
    private final AuthorId admin = AuthorId.of(UUID.randomUUID());
    private boolean isAdmin = true;
    private final Map<NoticeId, Notice> rows = new HashMap<>();
    private final Map<AuthorId, NoticeReader> readers = new HashMap<>();
    private final Clock clock = Clock.fixed(Instant.parse("2026-11-06T00:00:00.123456789Z"), ZoneOffset.UTC);
    private final NoticeRepository notices = new NoticeRepository() {
        @Override
        public Optional<Notice> findById(NoticeId id) {
            return Optional.ofNullable(rows.get(id));
        }

        @Override
        public Notice save(Notice n) {
            rows.put(n.id(), n);
            return n;
        }

        @Override
        public void delete(Notice n) {
            rows.remove(n.id());
        }

        @Override
        public void anonymize(AuthorId a) {
            rows.replaceAll((id, n) -> a.equals(n.author())
                    ? new Notice(
                            n.id(), n.title(), n.body(), n.pinned(), null, n.createdAt(), n.updatedAt(), n.version())
                    : n);
        }
    };
    private final NoticeReaderRepository readerRepo = new NoticeReaderRepository() {
        @Override
        public void save(NoticeReader r) {
            readers.put(r.userId(), r);
        }

        @Override
        public void delete(AuthorId user) {
            readers.remove(user);
        }
    };
    private final BulletinMembers members = new BulletinMembers() {
        @Override
        public boolean isAdmin(AuthorId user) {
            return isAdmin && user.equals(admin);
        }

        @Override
        public Map<AuthorId, Author> authors(Collection<AuthorId> ids) {
            return Map.of();
        }
    };
    private final NoticeAdminService service = new NoticeAdminService(new NoticeAdminTransactions(
            notices, members, new NoticeIdGenerator(clock, new java.security.SecureRandom()), clock));

    @Test
    void createEditDeletePreserveAuthorAndCreatedTime() {
        var created = service.create(admin, " 제목 ", " 본문 ", false);
        var id = new NoticeId(created.id());
        var editService = new NoticeAdminService(new NoticeAdminTransactions(
                notices,
                members,
                new NoticeIdGenerator(clock, new java.security.SecureRandom()),
                Clock.offset(clock, Duration.ofHours(1))));
        var edited = editService.edit(admin, id, " 새 제목 ", " 새 본문 ", true);
        assertThat(edited.createdAt()).isEqualTo(created.createdAt());
        assertThat(edited.updatedAt()).isEqualTo(created.updatedAt().plusSeconds(3600));
        assertThat(edited.author()).isEqualTo(admin.value());
        assertThat(edited.title()).isEqualTo("새 제목");
        assertThat(edited.pinned()).isTrue();
        assertThat(UUID.fromString(id.value()).version()).isEqualTo(7);
        assertThat(UUID.fromString(id.value()).variant()).isEqualTo(2);
        service.delete(admin, id);
        assertThat(rows).isEmpty();
    }

    @Test
    void databaseRoleIsCheckedOnEveryWrite() {
        var created = service.create(admin, "제목", "본문", false);
        isAdmin = false;
        assertThatThrownBy(() -> service.create(admin, "제목", "본문", false)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> service.edit(admin, new NoticeId(created.id()), "제목", "본문", false))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> service.delete(admin, new NoticeId(created.id())))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void unknownNoticeIsCommon404() {
        var id = NoticeId.of(UUID.randomUUID());
        assertThatThrownBy(() -> service.delete(admin, id))
                .isInstanceOf(NotFoundException.class)
                .satisfies(e -> assertThat(((AbstractException) e).errorCode()).isEqualTo(CommonErrorCode.NOT_FOUND));
        assertThatThrownBy(() -> service.edit(admin, id, "제목", "본문", false)).isInstanceOf(NotFoundException.class);
    }

    @Test
    void seenUsesInjectedClockAndCleanupKeepsNotice() {
        var readerService = new NoticeReaderService(new NoticeReaderTransactions(readerRepo, clock));
        readerService.seen(admin);
        readerService.seen(admin);
        assertThat(readers).hasSize(1);
        assertThat(readers.get(admin).lastSeenAt())
                .isEqualTo(clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS));
        service.create(admin, "제목", "본문", false);
        new BulletinAccountService(notices, readerService).deleteUser(admin);
        assertThat(readers).isEmpty();
        assertThat(rows.values())
                .singleElement()
                .satisfies(n -> assertThat(n.author()).isNull());
    }
}
