package com.jeeklee.loft.moderation.domain.model;

import static org.assertj.core.api.Assertions.*;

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
}
