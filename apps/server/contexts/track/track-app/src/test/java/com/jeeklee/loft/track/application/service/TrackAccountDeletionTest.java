package com.jeeklee.loft.track.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.track.application.repository.LibraryRepository;
import com.jeeklee.loft.track.domain.model.library.Library;
import java.util.*;
import org.junit.jupiter.api.Test;

class TrackAccountDeletionTest {
    @Test
    void locksBeforeDeletingAndAllowsReplay() {
        RecordingRepository repository = new RecordingRepository();
        TrackAccountDeletion deletion = new TrackAccountDeletion(repository);
        UUID owner = UUID.randomUUID();
        deletion.delete(owner);
        deletion.delete(owner);
        assertThat(repository.calls)
                .containsExactly("lock:" + owner, "delete:" + owner, "lock:" + owner, "delete:" + owner);
    }

    private static class RecordingRepository implements LibraryRepository {
        final List<String> calls = new ArrayList<>();

        @Override
        public void lock(UUID owner) {
            calls.add("lock:" + owner);
        }

        @Override
        public void deleteAccount(UUID owner) {
            calls.add("delete:" + owner);
        }

        @Override
        public Library load(UUID owner) {
            throw new AssertionError("cleanup must not load metadata");
        }

        @Override
        public void save(UUID owner, Library before, Library after) {
            throw new AssertionError("cleanup must not save a snapshot");
        }
    }
}
