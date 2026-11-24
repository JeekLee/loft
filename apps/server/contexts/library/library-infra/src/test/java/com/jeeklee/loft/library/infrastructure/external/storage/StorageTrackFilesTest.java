package com.jeeklee.loft.library.infrastructure.external.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import com.jeeklee.loft.library.application.service.TrackIdGenerator;
import com.jeeklee.loft.library.application.service.TrackMeta;
import com.jeeklee.loft.library.application.service.TrackService;
import com.jeeklee.loft.library.application.testing.InMemoryTrackObjectRemovals;
import com.jeeklee.loft.library.application.testing.InMemoryTrackRepository;
import com.jeeklee.loft.library.application.testing.InMemoryTrackWriteJournal;
import com.jeeklee.loft.library.application.testing.Mp3Fixtures;
import com.jeeklee.loft.library.application.testing.StubMp3Probe;
import com.jeeklee.loft.library.domain.model.common.MemberId;
import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.shared.storage.ObjectStore;
import com.jeeklee.loft.shared.storage.ObjectStoreException;
import java.io.ByteArrayInputStream;
import java.nio.file.Path;
import java.time.Clock;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.transaction.support.TransactionOperations;

class StorageTrackFilesTest {
    @Test
    void sharedStorageFailureStillReturnsUpl008WithoutARow(@TempDir Path staging) {
        ObjectStore storage = mock(ObjectStore.class);
        doThrow(new ObjectStoreException("OCI client unavailable"))
                .when(storage)
                .put(anyString(), any(), anyString());
        StorageTrackFiles objects = new StorageTrackFiles(storage);
        var uploads = new InMemoryTrackRepository();
        Clock clock = Clock.systemUTC();
        var service = new TrackService(
                uploads,
                new InMemoryTrackObjectRemovals(uploads, objects),
                objects,
                new InMemoryTrackWriteJournal(),
                new StubMp3Probe(),
                new TrackIdGenerator(clock, new SplittableRandom(7)),
                event -> {},
                clock,
                TransactionOperations.withoutTransaction(),
                staging);
        MemberId owner = new MemberId("0190a000-0000-7000-8000-0000000000aa");

        assertThatThrownBy(() -> service.upload(
                        owner, new ByteArrayInputStream(Mp3Fixtures.cbr(10)), "a.mp3", TrackMeta.empty(), null))
                .isInstanceOfSatisfying(
                        AbstractException.class,
                        failure -> assertThat(failure.errorCode().getCode()).isEqualTo("UPL-008"));
        assertThat(uploads.byOwner(owner)).isEmpty();
    }
}
