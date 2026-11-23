package com.jeeklee.loft.upload.infrastructure.storage;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.upload.application.testing.InMemoryUploadRepository;
import com.jeeklee.loft.upload.domain.model.common.MemberId;
import com.jeeklee.loft.upload.domain.model.upload.AudioFacts;
import com.jeeklee.loft.upload.domain.model.upload.Upload;
import com.jeeklee.loft.upload.domain.model.upload.UploadId;
import com.jeeklee.loft.upload.domain.model.upload.UploadTitle;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class UploadStoredObjectReferencesTest {
    @Test
    void protectsOnlyKeysOfLiveUploadRows() {
        var uploads = new InMemoryUploadRepository();
        var references = new UploadStoredObjectReferences(uploads);
        Upload upload = Upload.create(
                new UploadId("0190a000-0000-7000-8000-000000000001"),
                new MemberId("0190a000-0000-7000-8000-0000000000aa"),
                UploadTitle.of("song"),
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
