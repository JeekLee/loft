package com.jeeklee.loft.studio.domain.model;

import com.jeeklee.loft.studio.domain.model.announcement.AnnouncementBody;
import com.jeeklee.loft.studio.domain.model.announcement.AnnouncementLimits;
import com.jeeklee.loft.studio.domain.model.announcement.AnnouncementTitle;
import com.jeeklee.loft.studio.domain.model.announcement.StudioAnnouncement;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;

import static org.assertj.core.api.Assertions.*;

import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class StudioAnnouncementTest {
    private final StudioId studio = new StudioId("00000000-0000-0000-0000-000000000001");
    private final Instant now = Instant.parse("2026-11-10T15:00:00Z");

    private StudioAnnouncement notice(LocalDate start, LocalDate end, boolean pinned) {
        return StudioAnnouncement.create(UUID.randomUUID(), studio, "공지", "내용", start, end, pinned, now);
    }

    @Test
    void kstExclusiveEndAndUtcDateDifference() {
        var item = notice(LocalDate.of(2026, 11, 11), LocalDate.of(2026, 11, 11), false);
        assertThat(item.startsAt()).isEqualTo(now);
        assertThat(item.state(now.minusNanos(1))).isEqualTo(StudioAnnouncement.State.SCHEDULED);
        assertThat(item.state(Instant.parse("2026-11-11T14:59:59Z"))).isEqualTo(StudioAnnouncement.State.ACTIVE);
        assertThat(item.state(Instant.parse("2026-11-11T15:00:00Z"))).isEqualTo(StudioAnnouncement.State.ENDED);
        assertThat(item.startDate()).isEqualTo(LocalDate.of(2026, 11, 11));
        assertThat(item.endDate()).isEqualTo(LocalDate.of(2026, 11, 11));
    }

    @Test
    void normalizesTextAndCountsCodePoints() {
        assertThat(AnnouncementTitle.of("  e\u0301  ").value()).isEqualTo("é");
        assertThat(AnnouncementBody.of(" a\r\nb ").value()).isEqualTo("a\nb");
        assertThat(AnnouncementTitle.of("😀".repeat(40)).value()).hasSize(80);
        assertThatThrownBy(() -> AnnouncementTitle.of("x\ny")).hasMessageContaining("one line");
        assertThatThrownBy(() -> AnnouncementBody.of("a\rb")).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> AnnouncementBody.of("a\tb")).isInstanceOf(RuntimeException.class);
    }

    @Test
    void periodLimitsAndNonEndedCaps() {
        var today = LocalDate.of(2026, 11, 11);
        assertThatThrownBy(() -> notice(today, today.plusDays(30), false)).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> notice(today.plusDays(61), null, false)).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> notice(today.minusDays(2), today.minusDays(1), false))
                .isInstanceOf(RuntimeException.class);
        var ten = java.util.stream.IntStream.range(0, 10)
                .mapToObj(i -> notice(today, today, false))
                .toList();
        assertThatThrownBy(() -> AnnouncementLimits.check(ten, notice(today, today, false), now))
                .hasMessageContaining("10");
        var pin = notice(today, today, true);
        assertThatThrownBy(() -> AnnouncementLimits.check(List.of(pin), notice(today, today, true), now))
                .hasMessageContaining("pinned");
        assertThatThrownBy(() ->
                        AnnouncementLimits.check(List.of(notice(today, null, false)), notice(today, null, false), now))
                .hasMessageContaining("open-ended");
        AnnouncementLimits.check(List.of(pin.takeDown(0, now)), notice(today, null, true), now);
    }

    @Test
    void inclusiveThirtyDaysAndSixtyDayStartAreAllowedAndPastTextOnlyEditsStayEnded() {
        var today = LocalDate.of(2026, 11, 11);
        assertThat(notice(today, today.plusDays(29), false).endDate()).isEqualTo(today.plusDays(29));
        assertThat(notice(today.plusDays(60), today.plusDays(89), false).startDate())
                .isEqualTo(today.plusDays(60));
        var original = notice(today, today, false);
        var tomorrow = now.plus(Duration.ofDays(1));
        assertThat(original.edit("수정", "", today, today, false, 0, tomorrow).state(tomorrow))
                .isEqualTo(StudioAnnouncement.State.ENDED);
        assertThatThrownBy(() -> original.edit("수정", "", today.minusDays(1), today, false, 0, tomorrow))
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    void versionAndTakedownAndRepost() {
        var day = LocalDate.of(2026, 11, 11);
        var item = notice(day, day, false);
        var down = item.takeDown(0, now);
        assertThat(down.version()).isEqualTo(1);
        assertThat(down.endedAt()).isEqualTo(now);
        assertThatThrownBy(() -> down.takeDown(0, now)).isInstanceOf(RuntimeException.class);
        var repost = down.edit("다시", "", day, null, true, 1, now);
        assertThat(repost.takenDownAt()).isNull();
        assertThat(repost.version()).isEqualTo(2);
    }
}
