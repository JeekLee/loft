package com.jeeklee.loft.upload.infrastructure.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.shared.storage.ObjectStore;
import com.jeeklee.loft.shared.storage.ObjectStoreException;
import com.jeeklee.loft.upload.application.service.UploadIdGenerator;
import com.jeeklee.loft.upload.application.service.UploadMeta;
import com.jeeklee.loft.upload.application.service.UploadService;
import com.jeeklee.loft.upload.application.testing.InMemoryObjectRemovals;
import com.jeeklee.loft.upload.application.testing.InMemoryObjectWriteJournal;
import com.jeeklee.loft.upload.application.testing.InMemoryUploadRepository;
import com.jeeklee.loft.upload.application.testing.Mp3Fixtures;
import com.jeeklee.loft.upload.application.testing.StubMp3Probe;
import com.jeeklee.loft.upload.domain.model.common.MemberId;
import java.io.ByteArrayInputStream;
import java.nio.file.Path;
import java.time.Clock;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.transaction.support.TransactionOperations;

class StorageUploadObjectsTest {
    @Test
    void sharedStorageFailureStillReturnsUpl008WithoutARow(@TempDir Path staging) {
        ObjectStore storage = mock(ObjectStore.class);
        doThrow(new ObjectStoreException("OCI client unavailable"))
                .when(storage)
                .put(anyString(), any(), anyString());
        StorageUploadObjects objects = new StorageUploadObjects(storage);
        var uploads = new InMemoryUploadRepository();
        Clock clock = Clock.systemUTC();
        var service = new UploadService(
                uploads,
                new InMemoryObjectRemovals(uploads, objects),
                objects,
                new InMemoryObjectWriteJournal(),
                new StubMp3Probe(),
                new UploadIdGenerator(clock, new SplittableRandom(7)),
                event -> {},
                clock,
                TransactionOperations.withoutTransaction(),
                staging);
        MemberId owner = new MemberId("0190a000-0000-7000-8000-0000000000aa");

        assertThatThrownBy(() -> service.upload(
                        owner, new ByteArrayInputStream(Mp3Fixtures.cbr(10)), "a.mp3", UploadMeta.empty(), null))
                .isInstanceOfSatisfying(
                        AbstractException.class,
                        failure -> assertThat(failure.errorCode().getCode()).isEqualTo("UPL-008"));
        assertThat(uploads.byOwner(owner)).isEmpty();
    }
}
