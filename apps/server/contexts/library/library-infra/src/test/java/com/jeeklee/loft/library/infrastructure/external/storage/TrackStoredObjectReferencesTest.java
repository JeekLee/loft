package com.jeeklee.loft.library.infrastructure.external.storage;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.library.application.testing.InMemoryTrackRepository;
import com.jeeklee.loft.library.domain.model.common.MemberId;
import com.jeeklee.loft.library.domain.model.track.AudioFacts;
import com.jeeklee.loft.library.domain.model.track.TrackId;
import com.jeeklee.loft.library.domain.model.track.TrackTitle;
import com.jeeklee.loft.library.domain.model.track.UploadTrack;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class TrackStoredObjectReferencesTest {
    @Test
    void protectsOnlyKeysOfLiveUploadRows() {
        var uploads = new InMemoryTrackRepository();
        var references = new TrackStoredObjectReferences(uploads);
        UploadTrack upload = UploadTrack.create(
                new TrackId("0190a000-0000-7000-8000-000000000001"),
                new MemberId("0190a000-0000-7000-8000-0000000000aa"),
                TrackTitle.of("song"),
                new AudioFacts(1000, null, null),
                100,
                null,
                Instant.parse("2026-11-05T10:00:00Z"));
        assertThat(references.inUse(upload.audioKey())).isFalse();
        uploads.add(upload);
        assertThat(references.inUse(upload.audioKey())).isTrue();
        assertThat(references.inUse("covers/" + upload.id() + "-0123456789abcdef.png"))
                .isFalse();
        assertThat(references.inUse("door-photos/" + upload.id() + "/1.png")).isFalse();
        uploads.remove(upload.id());
        assertThat(references.inUse(upload.audioKey())).isFalse();
    }
}
