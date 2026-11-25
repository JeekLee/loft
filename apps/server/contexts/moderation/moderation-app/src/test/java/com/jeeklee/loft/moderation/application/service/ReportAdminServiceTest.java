package com.jeeklee.loft.moderation.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.moderation.application.dto.ReportCursor;
import com.jeeklee.loft.moderation.application.dto.ReportPage;
import com.jeeklee.loft.moderation.application.dto.ReportView;
import com.jeeklee.loft.moderation.application.port.ReportableDoorPhotos;
import com.jeeklee.loft.moderation.application.support.FakeMembers;
import com.jeeklee.loft.moderation.application.support.InMemoryModeration;
import com.jeeklee.loft.moderation.application.support.MutableClock;
import com.jeeklee.loft.moderation.domain.exception.ModerationErrorCode;
import com.jeeklee.loft.moderation.domain.model.common.MemberId;
import com.jeeklee.loft.moderation.domain.model.report.ReportContext;
import com.jeeklee.loft.moderation.domain.model.report.ReportId;
import com.jeeklee.loft.moderation.domain.model.report.ReportReason;
import com.jeeklee.loft.moderation.domain.model.report.ReportedMessage;
import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ErrorCode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class ReportAdminServiceTest {

    private final InMemoryModeration store = new InMemoryModeration();
    private final FakeMembers members = new FakeMembers();
    private final MutableClock clock = new MutableClock(Instant.parse("2026-11-05T10:00:00Z"));
    private final Map<String, ReportableDoorPhotos.Photo> photos = new HashMap<>();
    private final ReportService filing = new ReportService(new ReportTransactions(
            store,
            members,
            (reporter, target) -> ReportContext.snapshot(
                    target.nicknameIfSet().map(n -> n.display()).orElse(null), clock.instant()),
            studio -> Optional.ofNullable(photos.get(studio)),
            new ReportIdGenerator(clock, new java.security.SecureRandom()),
            clock));
    private final ReportAdminService service = new ReportAdminService(
            new ReportAdminTransactions(store, members, studio -> Optional.ofNullable(photos.get(studio))));

    private final MemberId admin = members.addAdmin("관리인", "0000");
    private final MemberId alice = members.add("앨리스", "0001");
    private final MemberId bob = members.add("밥", "0002");

    @Test
    void adminSubjectKeepsReportedVersionButResolvesCurrentPhoto() {
        String studio = UUID.randomUUID().toString();
        photos.put(studio, new ReportableDoorPhotos.Photo(bob, 4, "밥의 방", 2, 1));
        filing.fileDoorPhoto(alice, studio, ReportReason.SPAM, null);
        photos.put(studio, new ReportableDoorPhotos.Photo(bob, 5, "밥의 방", 2, 1));
        var subject = service.page(admin, null, null).items().get(0).subject();
        assertThat(subject.photoVersion()).isEqualTo(4);
        assertThat(subject.currentPhotoVersion()).isEqualTo(5);
        assertThat(subject.studioName()).isEqualTo("밥의 방");
        assertThat(subject.floor()).isEqualTo(2);
        assertThat(subject.slot()).isEqualTo(1);
    }

    @Test
    void aMessageReportShowsItsSnapshotAfterTheSenderIsGone() {
        ReportedMessage message = new ReportedMessage(
                "0190f5a0-0000-7000-8000-000000000001",
                "0190f5a0-0000-7000-8000-000000000002",
                "광고 보세요",
                Instant.parse("2026-11-05T09:00:00Z"));
        filing.fileMessage(alice, bob, message, ReportReason.SPAM, null);
        members.delete(bob);

        ReportView view = service.page(admin, null, null).items().get(0);
        assertThat(view.targetId()).isEqualTo(bob.value());
        assertThat(view.targetName()).isNull();
        assertThat(view.context().targetNickname()).isEqualTo("밥#0002");
        assertThat(view.subject().kind()).isEqualTo("MESSAGE");
        assertThat(view.subject().message())
                .isEqualTo(com.jeeklee.loft.moderation.application.dto.ReportMessageView.of(message));
        assertThat(view.subject().studioId()).isNull();
    }

    @Test
    void onlyCurrentAdminsMayList() {
        assertCode(() -> service.page(alice, null, null), CommonErrorCode.FORBIDDEN);
        members.delete(admin);
        assertCode(() -> service.page(admin, null, null), CommonErrorCode.FORBIDDEN);
    }

    @Test
    void newestFirstWithNamesThatGoNullOnceDeleted() {
        ReportId older = filing.file(alice, bob, ReportReason.HARASSMENT, null);
        clock.advance(Duration.ofSeconds(1));
        ReportId newer = filing.file(bob, alice, ReportReason.OTHER, "설명");
        members.delete(bob);

        ReportPage page = service.page(admin, null, null);

        assertThat(page.nextCursor()).isNull();
        assertThat(page.items()).extracting(ReportView::id).containsExactly(newer.value(), older.value());
        ReportView first = page.items().get(0);
        assertThat(first.reporterId()).isEqualTo(bob.value());
        assertThat(first.reporterName()).isNull();
        assertThat(first.targetName()).isEqualTo("앨리스#0001");
        assertThat(first.detail()).isEqualTo("설명");
        // The context keeps the name the target had when reported.
        assertThat(page.items().get(1).targetName()).isNull();
        assertThat(page.items().get(1).context().targetNickname()).isEqualTo("밥#0002");
    }

    @Test
    void keysetPagesWalkEveryReportOnceEvenWithEqualTimestamps() {
        List<ReportId> filed = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            filed.add(filing.file(alice, bob, ReportReason.SPAM, null));
            if (i % 2 == 1) {
                clock.advance(Duration.ofMillis(1)); // pairs share a timestamp: the id breaks the tie
            }
        }
        List<String> seen = new ArrayList<>();
        @Nullable String cursor = null;
        int pages = 0;
        do {
            ReportPage page = service.page(admin, cursor, 3);
            page.items().forEach(item -> seen.add(item.id()));
            cursor = page.nextCursor();
            pages++;
        } while (cursor != null);

        assertThat(pages).isEqualTo(3);
        assertThat(seen)
                .containsExactlyInAnyOrderElementsOf(
                        filed.stream().map(ReportId::value).toList())
                .doesNotHaveDuplicates();
        assertThat(seen)
                .isEqualTo(store.newestFirst(null, 100).stream()
                        .map(r -> r.id().value())
                        .toList());
    }

    @Test
    void exactlyFullLastPageHasNoNextCursor() {
        for (int i = 0; i < 3; i++) {
            filing.file(alice, bob, ReportReason.SPAM, null);
        }

        assertThat(service.page(admin, null, 3).nextCursor()).isNull();
        assertThat(service.page(admin, null, 2).nextCursor()).isNotNull();
    }

    @Test
    void limitDefaultsTo20AndStaysWithin1To100() {
        for (int i = 0; i < 25; i++) {
            filing.file(alice, bob, ReportReason.SPAM, null);
        }

        assertThat(service.page(admin, null, null).items()).hasSize(20);
        assertThat(service.page(admin, null, 100).items()).hasSize(25);
        assertCode(() -> service.page(admin, null, 0), CommonErrorCode.INVALID_REQUEST);
        assertCode(() -> service.page(admin, null, 101), CommonErrorCode.INVALID_REQUEST);
    }

    @Test
    void malformedCursorsAreRefused() {
        assertCode(() -> service.page(admin, "not base64!", null), ModerationErrorCode.INVALID_CURSOR);
        assertCode(() -> service.page(admin, "bm9iYXI", null), ModerationErrorCode.INVALID_CURSOR); // "nobar"
        assertCode(() -> service.page(admin, "eHx5", null), ModerationErrorCode.INVALID_CURSOR); // "x|y"
    }

    @Test
    void cursorRoundTrips() {
        ReportCursor cursor = new ReportCursor(
                Instant.parse("2026-11-05T10:00:00.123456Z"), new ReportId("0190f5a0-0000-7000-8000-0000000000ff"));

        assertThat(ReportCursor.decode(cursor.encode())).isEqualTo(cursor);
    }

    private static void assertCode(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOf(AbstractException.class)
                .extracting(e -> ((AbstractException) e).errorCode())
                .isEqualTo(code);
    }
}
