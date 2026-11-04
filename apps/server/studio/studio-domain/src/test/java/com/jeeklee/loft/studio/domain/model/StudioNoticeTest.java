package com.jeeklee.loft.studio.domain.model;

import static com.jeeklee.loft.studio.domain.model.StudioFixtures.NOW;
import static com.jeeklee.loft.studio.domain.model.StudioFixtures.OWNER;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class StudioNoticeTest {

    private static final NoticeId NOTICE_ID = new NoticeId("0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a61");

    @Test
    void ackIsRecordedOnceAndIsIdempotent() {
        StudioNotice notice = StudioNotice.create(
                NOTICE_ID, OWNER, NoticeKind.APPROVED, StudioName.of("루나의 방"), null, FloorSlot.of(3, 2), NOW);
        assertThat(notice.acked()).isFalse();

        StudioNotice acked = notice.ack(NOW.plusSeconds(5));
        assertThat(acked.acked()).isTrue();
        assertThat(acked.ackedAt()).isEqualTo(NOW.plusSeconds(5));
        assertThat(acked.ack(NOW.plusSeconds(99))).isEqualTo(acked);
    }
}
