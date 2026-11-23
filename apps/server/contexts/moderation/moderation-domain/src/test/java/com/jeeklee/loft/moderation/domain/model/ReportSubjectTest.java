package com.jeeklee.loft.moderation.domain.model;

import com.jeeklee.loft.moderation.domain.model.common.ReportStudioId;
import com.jeeklee.loft.moderation.domain.model.report.ReportSubject;
import com.jeeklee.loft.moderation.domain.model.report.ReportedMessage;

import static org.assertj.core.api.Assertions.*;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReportSubjectTest {
    @Test
    void memberHasNoPhotoCoordinates() {
        assertThat(ReportSubject.member().kind()).isEqualTo(ReportSubject.Kind.MEMBER);
        assertThat(ReportSubject.member().studioId()).isNull();
    }

    @Test
    void photoRequiresStudioAndPositiveVersion() {
        String id = UUID.randomUUID().toString();
        assertThat(ReportSubject.doorPhoto(id, 42).photoVersion()).isEqualTo(42);
        assertThatThrownBy(() -> ReportSubject.doorPhoto(id, 0)).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> ReportSubject.doorPhoto("", 42)).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> new ReportSubject(ReportSubject.Kind.MEMBER, new ReportStudioId(id), 42L))
                .isInstanceOf(RuntimeException.class);
    }

    private static final String MESSAGE_ID = "0190f5a0-0000-7000-8000-000000000001";
    private static final String CONVERSATION_ID = "0190f5a0-0000-7000-8000-000000000002";
    private static final Instant SENT = Instant.parse("2026-11-16T09:00:00Z");

    @Test
    void messageCarriesItsSnapshotAndNoStudio() {
        ReportedMessage snapshot = new ReportedMessage(MESSAGE_ID, CONVERSATION_ID, "안녕\n<b>광고</b>", SENT);
        ReportSubject subject = ReportSubject.message(snapshot);

        assertThat(subject.kind()).isEqualTo(ReportSubject.Kind.MESSAGE);
        assertThat(subject.message()).isEqualTo(snapshot);
        assertThat(subject.studioId()).isNull();
        assertThat(subject.photoVersion()).isNull();
        assertThat(ReportSubject.member().message()).isNull();
        assertThatThrownBy(() -> new ReportSubject(ReportSubject.Kind.MESSAGE, null, null, null))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> new ReportSubject(ReportSubject.Kind.MEMBER, null, null, snapshot))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() ->
                        new ReportSubject(ReportSubject.Kind.MESSAGE, new ReportStudioId(MESSAGE_ID), null, snapshot))
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    void messageSnapshotNeedsIdsTextAndTime() {
        assertThatThrownBy(() -> new ReportedMessage("", CONVERSATION_ID, "본문", SENT))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> new ReportedMessage(MESSAGE_ID, "x".repeat(37), "본문", SENT))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> new ReportedMessage(MESSAGE_ID, CONVERSATION_ID, "", SENT))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> new ReportedMessage(MESSAGE_ID, CONVERSATION_ID, "가".repeat(2001), SENT))
                .isInstanceOf(RuntimeException.class);
        // Kept exactly as sent: whitespace and markup are evidence, not formatting.
        assertThat(new ReportedMessage(MESSAGE_ID, CONVERSATION_ID, "  가\n ", SENT).body())
                .isEqualTo("  가\n ");
    }
}
