package com.jeeklee.loft.moderation.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.moderation.application.port.ReportContextSource;
import com.jeeklee.loft.moderation.application.port.ReportableDoorPhotos;
import com.jeeklee.loft.moderation.application.support.FakeMembers;
import com.jeeklee.loft.moderation.application.support.InMemoryModeration;
import com.jeeklee.loft.moderation.application.support.MutableClock;
import com.jeeklee.loft.moderation.domain.exception.ModerationErrorCode;
import com.jeeklee.loft.moderation.domain.model.common.MemberId;
import com.jeeklee.loft.moderation.domain.model.report.Report;
import com.jeeklee.loft.moderation.domain.model.report.ReportContext;
import com.jeeklee.loft.moderation.domain.model.report.ReportId;
import com.jeeklee.loft.moderation.domain.model.report.ReportReason;
import com.jeeklee.loft.moderation.domain.model.report.ReportSubject;
import com.jeeklee.loft.moderation.domain.model.report.ReportedMessage;
import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.shared.exception.ErrorCode;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

class ReportServiceTest {

    private final InMemoryModeration store = new InMemoryModeration();
    private final FakeMembers members = new FakeMembers();
    private final MutableClock clock = new MutableClock(Instant.parse("2026-11-05T10:00:00Z"));
    private final ReportContextSource contexts = (reporter, target) ->
            ReportContext.snapshot(target.nicknameIfSet().map(n -> n.display()).orElse(null), clock.instant());
    private final Map<String, ReportableDoorPhotos.Photo> photos = new HashMap<>();
    private final ReportService service = new ReportService(
            store,
            members,
            contexts,
            studioId -> Optional.ofNullable(photos.get(studioId)),
            new ReportIdGenerator(clock, new java.security.SecureRandom()),
            clock);

    private final MemberId alice = members.add("앨리스", "0001");
    private final MemberId bob = members.add("밥", "0002");

    @Test
    void storesTheReportWithItsServerSideContext() {
        ReportId id = service.file(alice, bob, ReportReason.SPAM, " 광고 ");

        assertThat(store.reports())
                .containsExactly(new Report(
                        id,
                        alice,
                        bob,
                        ReportReason.SPAM,
                        Optional.of("광고"),
                        ReportContext.snapshot("밥#0002", clock.instant()),
                        clock.instant()));
    }

    @Test
    void refusesSelfUnknownAndBadDetails() {
        assertCode(() -> service.file(alice, alice, ReportReason.SPAM, null), ModerationErrorCode.CANNOT_REPORT_SELF);
        assertCode(
                () -> service.file(alice, MemberId.of(UUID.randomUUID()), ReportReason.SPAM, null),
                ModerationErrorCode.USER_NOT_FOUND);
        assertCode(() -> service.file(alice, bob, ReportReason.OTHER, ""), ModerationErrorCode.REPORT_DETAIL_REQUIRED);
        assertCode(
                () -> service.file(alice, bob, ReportReason.HARASSMENT, "가".repeat(501)),
                ModerationErrorCode.REPORT_DETAIL_TOO_LONG);
        assertThat(store.reports()).isEmpty();
    }

    @Test
    void photoTargetAndVersionAreDerivedFromStudio() {
        String studio = UUID.randomUUID().toString();
        photos.put(studio, new ReportableDoorPhotos.Photo(bob, 41, "밥의 방", 2, 1));
        ReportId id = service.fileDoorPhoto(alice, studio, ReportReason.SPAM, null);
        Report saved = store.reports().stream()
                .filter(r -> r.id().equals(id))
                .findFirst()
                .orElseThrow();
        assertThat(saved.target()).isEqualTo(bob);
        assertThat(saved.subject().photoVersion()).isEqualTo(41);
        assertCode(
                () -> service.fileDoorPhoto(bob, studio, ReportReason.SPAM, null),
                ModerationErrorCode.CANNOT_REPORT_SELF);
        assertCode(
                () -> service.fileDoorPhoto(alice, UUID.randomUUID().toString(), ReportReason.SPAM, null),
                ModerationErrorCode.DOOR_PHOTO_NOT_FOUND);
        photos.put(studio, new ReportableDoorPhotos.Photo(bob, 0, "밥의 방", 2, 1));
        assertCode(
                () -> service.fileDoorPhoto(alice, studio, ReportReason.SPAM, null),
                ModerationErrorCode.DOOR_PHOTO_NOT_FOUND);
    }

    private final ReportedMessage message = new ReportedMessage(
            "0190f5a0-0000-7000-8000-000000000001",
            "0190f5a0-0000-7000-8000-000000000002",
            "광고\n<b>사세요</b>",
            Instant.parse("2026-11-05T09:59:00Z"));

    @Test
    void aMessageReportTargetsTheSenderAndKeepsTheSnapshot() {
        ReportId id = service.fileMessage(alice, bob, message, ReportReason.SPAM, " 광고 ");

        assertThat(store.reports())
                .containsExactly(new Report(
                        id,
                        alice,
                        bob,
                        ReportReason.SPAM,
                        Optional.of("광고"),
                        ReportContext.snapshot("밥#0002", clock.instant()),
                        clock.instant(),
                        ReportSubject.message(message)));
    }

    @Test
    void aMessageReportFollowsTheMemberReportRules() {
        assertCode(
                () -> service.fileMessage(alice, alice, message, ReportReason.SPAM, null),
                ModerationErrorCode.CANNOT_REPORT_SELF);
        assertCode(
                () -> service.fileMessage(alice, MemberId.of(UUID.randomUUID()), message, ReportReason.SPAM, null),
                ModerationErrorCode.USER_NOT_FOUND);
        assertCode(
                () -> service.fileMessage(alice, bob, message, ReportReason.OTHER, " "),
                ModerationErrorCode.REPORT_DETAIL_REQUIRED);
        assertCode(
                () -> service.fileMessage(alice, bob, message, ReportReason.SPAM, "가".repeat(501)),
                ModerationErrorCode.REPORT_DETAIL_TOO_LONG);
        assertThat(store.reports()).isEmpty();
    }

    @Test
    void theSameMessageMayBeReportedAgainLikeAnyReport() {
        // No per-subject dedupe exists for reports; the shared "report" request budget (5 per 10 min) is the limit.
        ReportId first = service.fileMessage(alice, bob, message, ReportReason.SPAM, null);
        ReportId second = service.fileMessage(alice, bob, message, ReportReason.HARASSMENT, null);

        assertThat(first).isNotEqualTo(second);
        assertThat(store.reports()).hasSize(2);
    }

    @Test
    void idsAreVersion7AndTimeOrdered() {
        ReportId first = new ReportIdGenerator(clock, new java.security.SecureRandom()).next();
        clock.advance(java.time.Duration.ofMillis(1));
        ReportId second = new ReportIdGenerator(clock, new java.security.SecureRandom()).next();

        assertThat(first.uuid().version()).isEqualTo(7);
        assertThat(first.uuid().variant()).isEqualTo(2);
        assertThat(first.uuid().getMostSignificantBits() >>> 16)
                .isEqualTo(Instant.parse("2026-11-05T10:00:00Z").toEpochMilli());
        assertThat(first.value().compareTo(second.value())).isNegative();
    }

    private static void assertCode(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOf(AbstractException.class)
                .extracting(e -> ((AbstractException) e).errorCode())
                .isEqualTo(code);
    }
}
