package com.jeeklee.loft.studio.application.service;

import static org.assertj.core.api.Assertions.*;

import com.jeeklee.loft.studio.application.port.DoorPhotoStore;
import com.jeeklee.loft.studio.application.repository.StudioRepository;
import com.jeeklee.loft.studio.domain.model.*;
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
            studios, photos, new DoorPhotoValidator(rgb -> rgb == 0x6e96e6), event -> {}, new Transactions());

    @Test
    void ownerOnlyAndEndedStudioRejected() throws Exception {
        studios.available = false;
        assertThatThrownBy(() -> doors.put(owner, DoorPhotoValidatorTest.png(20, 0xff6e96e6)))
                .hasMessageContaining("own");
        studios.available = true;
        studios.current = original.returnStudio(Instant.EPOCH);
        assertThatThrownBy(() -> doors.plate(owner, DoorPlateColor.SKY)).hasMessageContaining("state");
        assertThat(calls).isEmpty();
    }

    @Test
    void replacingDeletesOldOnlyAfterCommit() throws Exception {
        studios.current = original.replaceDoorPhoto("old");
        assertThat(doors.put(owner, DoorPhotoValidatorTest.png(20, 0xff6e96e6))).isEqualTo(2);
        assertThat(calls).containsExactly("put:2.png", "save", "delete:old");
    }

    @Test
    void failedStorageDoesNotSaveAndQueuesPartialObject() throws Exception {
        photos.fail = true;
        assertThatThrownBy(() -> doors.put(owner, DoorPhotoValidatorTest.png(20, 0xff6e96e6)))
                .hasMessageContaining("storage");
        assertThat(studios.current).isEqualTo(original);
        assertThat(calls).containsExactly("put:1.png", "delete:1.png");
    }

    @Test
    void failedDatabaseQueuesNewObjectAndKeepsOld() throws Exception {
        studios.current = original.replaceDoorPhoto("old");
        studios.fail = true;
        assertThatThrownBy(() -> doors.put(owner, DoorPhotoValidatorTest.png(20, 0xff6e96e6)))
                .hasMessageContaining("database");
        assertThat(calls).containsExactly("put:2.png", "save", "delete:2.png");
        assertThat(studios.current.doorPhoto().key()).isEqualTo("old");
    }

    class FakeStudios implements StudioRepository {
        Studio current = original;
        boolean available = true;
        boolean fail;

        public Optional<Studio> findById(StudioId id) {
            return Optional.of(current);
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
        boolean fail;

        public void put(String key, byte[] bytes) {
            calls.add("put:" + tail(key));
            if (fail) throw new IllegalStateException("storage");
        }

        public byte[] read(String key) {
            return new byte[0];
        }

        public void delete(String key) {
            calls.add("delete:" + tail(key));
        }

        String tail(String key) {
            return key.substring(key.lastIndexOf('/') + 1);
        }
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
