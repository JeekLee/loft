package com.jeeklee.loft.shared.setting.storage.oci;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.jeeklee.loft.shared.setting.storage.scheduler.OciParCleanup;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

/** Review P3 M3: no OCI call until the store has been used; a failing run is one WARN, never a thrown error. */
class OciParCleanupTest {

    final OciObjectStoreTest.FakeOciStorageClient oci = new OciObjectStoreTest.FakeOciStorageClient();
    final OciObjectStore store = new OciObjectStore(
            oci,
            OciObjectStoreTest.ENDPOINT,
            new OciObjectStoreTest.MutableClock(Instant.parse("2026-11-05T10:00:00Z")));
    final AtomicBoolean used = new AtomicBoolean();
    final OciParCleanup cleanup = new OciParCleanup(store, used::get, Duration.ofMinutes(10), Duration.ofDays(1));

    @Test
    void aStoreThatWasNeverUsedIsNotAsked() {
        cleanup.run();

        assertThat(oci.listedWithPrefix).isEmpty();
    }

    @Test
    void aUsedStoreIsCleanedUp() {
        used.set(true);

        cleanup.run();

        assertThat(oci.listedWithPrefix).containsExactly(OciObjectStore.PAR_NAME_PREFIX);
    }

    @Test
    void aFailureDoesNotEscape() {
        used.set(true);
        oci.failNext = new IllegalStateException("401 NotAuthenticated");

        assertThatCode(cleanup::run).doesNotThrowAnyException();
    }
}
