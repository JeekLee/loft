package com.jeeklee.loft.moderation.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.moderation.domain.model.ContextPosition;
import com.jeeklee.loft.moderation.domain.model.MemberId;
import com.jeeklee.loft.moderation.domain.model.Report;
import com.jeeklee.loft.moderation.domain.model.ReportContext;
import com.jeeklee.loft.moderation.domain.model.ReportId;
import com.jeeklee.loft.moderation.domain.model.ReportReason;
import com.jeeklee.loft.moderation.domain.model.ReportSubject;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReportEntityMapperTest {

    private static final Instant AT = Instant.parse("2026-11-05T10:00:00.123456Z");

    @Test
    void photoSubjectAndLegacyMemberSubjectRoundTrip() {
        var reporter = MemberId.of(UUID.randomUUID());
        var owner = MemberId.of(UUID.randomUUID());
        var id = ReportId.of(UUID.randomUUID());
        var report = Report.file(
                id,
                reporter,
                owner,
                ReportReason.SPAM,
                null,
                ReportContext.snapshot(null, AT),
                AT,
                ReportSubject.doorPhoto("room", 41));
        assertThat(ReportEntityMapper.toDomain(ReportEntityMapper.toEntity(report)))
                .isEqualTo(report);
        var member = Report.file(id, reporter, owner, ReportReason.SPAM, null, ReportContext.snapshot(null, AT), AT);
        assertThat(ReportEntityMapper.toDomain(ReportEntityMapper.toEntity(member))
                        .subject()
                        .kind())
                .isEqualTo(ReportSubject.Kind.MEMBER);
    }

    @Test
    void minimalContextIsASmallObject() {
        String json = ReportEntityMapper.write(ReportContext.snapshot("밥#0002", AT));

        assertThat(json).isEqualTo("{\"targetNickname\":\"밥#0002\",\"capturedAt\":\"2026-11-05T10:00:00.123456Z\"}");
        assertThat(ReportEntityMapper.read(json)).isEqualTo(ReportContext.snapshot("밥#0002", AT));
    }

    @Test
    void locatedContextRoundTrips() {
        ReportContext context = ReportContext.snapshot(null, AT)
                .withLocation("2", new ContextPosition(16.5, 48), new ContextPosition(80, 96.25));

        assertThat(ReportEntityMapper.read(ReportEntityMapper.write(context))).isEqualTo(context);
    }

    @Test
    void unknownKeysOfLaterVersionsAreIgnored() {
        assertThat(ReportEntityMapper.read("{\"capturedAt\":\"2026-11-05T10:00:00.123456Z\",\"roomId\":\"studio-3\"}"))
                .isEqualTo(ReportContext.snapshot(null, AT));
    }
}
