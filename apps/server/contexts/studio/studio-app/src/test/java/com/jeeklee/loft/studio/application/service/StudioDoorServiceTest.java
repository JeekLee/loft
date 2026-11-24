package com.jeeklee.loft.studio.application.service;

import static org.assertj.core.api.Assertions.*;

import com.jeeklee.loft.studio.application.port.DoorPhotoStore;
import com.jeeklee.loft.studio.application.repository.StudioRepository;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.common.StudioIntro;
import com.jeeklee.loft.studio.domain.model.common.StudioName;
import com.jeeklee.loft.studio.domain.model.studio.DoorPlateColor;
import com.jeeklee.loft.studio.domain.model.studio.FloorSlot;
import com.jeeklee.loft.studio.domain.model.studio.Studio;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

class StudioDoorServiceTest {
    private final MemberId owner = new MemberId("0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a5b");
    private final Studio original = Studio.allocate(
            new StudioId("0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a5c"),
            FloorSlot.of(2, 1),
            StudioName.of("방"),
            StudioIntro.of("private"),
            owner,
            Instant.EPOCH);
    private final List<String> calls = new ArrayList<>();
    private final FakeStudios studios = new FakeStudios();
    private final FakePhotos photos = new FakePhotos();
    private final StudioDoorService doors = new StudioDoorService(
            studios,
            photos,
            new DoorPhotoValidator(),
            transactional(new StudioDoorTransactions(studios, photos, event -> {})));

    @Test
    void aFailedOldObjectEnqueueCannotCommitTheReplacement() throws Exception {
        studios.current = original.replaceDoorPhoto("old");
        Studio before = studios.current;
        photos.queueFail = true;
        assertThatThrownBy(() -> doors.put(owner, DoorPhotoValidatorTest.png(96, 0xff6e96e6)))
                .hasMessageContaining("queue");
        assertThat(studios.current).isEqualTo(before);
    }

    @Test
    void aBlockedColdReadDoesNotBlockAWarmUnrelatedPhoto() throws Exception {
        Studio warm = original.replaceDoorPhoto("warm");
        Studio cold = Studio.allocate(
                        new StudioId("cold"),
                        FloorSlot.of(2, 2),
                        StudioName.of("cold"),
                        StudioIntro.of(""),
                        owner,
                        Instant.EPOCH)
                .replaceDoorPhoto("cold");
        studios.reads.put(warm.id(), warm);
        studios.reads.put(cold.id(), cold);
        doors.read(warm.id(), 1);
        photos.block = true;
        var executor = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var blocked = executor.submit(() -> doors.read(cold.id(), 1));
            assertThat(photos.started.await(2, java.util.concurrent.TimeUnit.SECONDS))
                    .isTrue();
            var hit = executor.submit(() -> doors.read(warm.id(), 1));
            assertThat(hit.get(1, java.util.concurrent.TimeUnit.SECONDS)).isEmpty();
            photos.release.countDown();
            blocked.get(2, java.util.concurrent.TimeUnit.SECONDS);
        } finally {
            photos.release.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    void ownerOnlyAndEndedStudioRejected() throws Exception {
        studios.available = false;
        assertThatThrownBy(() -> doors.put(owner, DoorPhotoValidatorTest.png(96, 0xff6e96e6)))
                .hasMessageContaining("own");
        studios.available = true;
        studios.current = original.returnStudio(Instant.EPOCH);
        assertThatThrownBy(() -> doors.plate(owner, DoorPlateColor.SKY)).hasMessageContaining("state");
        assertThat(calls).isEmpty();
    }

    @Test
    void replacementEnqueuesOldRemovalBeforeSavingTheNewReference() throws Exception {
        studios.current = original.replaceDoorPhoto("old");
        assertThat(doors.put(owner, DoorPhotoValidatorTest.png(96, 0xff6e96e6))).isEqualTo(2);
        assertThat(calls).containsExactly("put:2.png", "delete:old", "save", "confirm:2.png");
    }

    @Test
    void failedStorageDoesNotSaveAndQueuesPartialObject() throws Exception {
        photos.fail = true;
        assertThatThrownBy(() -> doors.put(owner, DoorPhotoValidatorTest.png(96, 0xff6e96e6)))
                .hasMessageContaining("storage");
        assertThat(studios.current).isEqualTo(original);
        assertThat(calls).containsExactly("put:1.png", "discard:1.png");
    }

    @Test
    void failedDatabaseQueuesNewObjectAndKeepsOld() throws Exception {
        studios.current = original.replaceDoorPhoto("old");
        studios.fail = true;
        assertThatThrownBy(() -> doors.put(owner, DoorPhotoValidatorTest.png(96, 0xff6e96e6)))
                .hasMessageContaining("database");
        assertThat(calls).containsExactly("put:2.png", "delete:old", "save", "discard:2.png");
        assertThat(studios.current.doorPhoto().key()).isEqualTo("old");
    }

    @Test
    void servesStoredLegacyPhotosUnchanged() throws Exception {
        studios.current = original.replaceDoorPhoto("legacy");
        photos.stored = DoorPhotoValidatorTest.png(20, 0xff010203);
        assertThat(doors.read(original.id(), 1)).isEqualTo(photos.stored);
        assertThat(calls).isEmpty();
    }

    class FakeStudios implements StudioRepository {
        Studio current = original;
        final Map<StudioId, Studio> reads = new HashMap<>();
        boolean available = true;
        boolean fail;

        public Optional<Studio> findById(StudioId id) {
            return Optional.of(reads.getOrDefault(id, current));
        }

        public Optional<Studio> findActiveByOwner(MemberId member) {
            return available ? Optional.of(current) : Optional.empty();
        }

        public List<Studio> findActive() {
            return List.of(current);
        }

        public Studio save(Studio studio) {
            calls.add("save");
            if (fail) throw new IllegalStateException("database");
            current = studio;
            return studio;
        }
    }

    class FakePhotos implements DoorPhotoStore {
        byte[] stored = new byte[0];
        boolean fail;
        boolean queueFail;
        boolean block;
        final java.util.concurrent.CountDownLatch started = new java.util.concurrent.CountDownLatch(1);
        final java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);

        public void put(String key, byte[] bytes) {
            calls.add("put:" + tail(key));
            if (fail) throw new IllegalStateException("storage");
        }

        public byte[] read(String key) {
            if (block && key.equals("cold")) {
                started.countDown();
                try {
                    release.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(e);
                }
            }
            return stored;
        }

        public void confirm(String key) {
            calls.add("confirm:" + tail(key));
        }

        public void discard(String key) {
            calls.add("discard:" + tail(key));
        }

        public void delete(String key) {
            calls.add("delete:" + tail(key));
            if (queueFail) throw new IllegalStateException("queue");
        }

        String tail(String key) {
            return key.substring(key.lastIndexOf('/') + 1);
        }
    }

    private static StudioDoorTransactions transactional(StudioDoorTransactions target) {
        var proxy = new org.springframework.aop.framework.ProxyFactory(target);
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new org.springframework.transaction.interceptor.TransactionInterceptor(
                new Transactions(),
                new org.springframework.transaction.annotation.AnnotationTransactionAttributeSource()));
        return (StudioDoorTransactions) proxy.getProxy();
    }

    static class Transactions extends AbstractPlatformTransactionManager {
        protected Object doGetTransaction() {
            return new Object();
        }

        protected void doBegin(Object tx, TransactionDefinition definition) {}

        protected void doCommit(DefaultTransactionStatus status) {}

        protected void doRollback(DefaultTransactionStatus status) {}
    }
}
