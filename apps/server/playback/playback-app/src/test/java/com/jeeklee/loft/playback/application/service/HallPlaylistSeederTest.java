package com.jeeklee.loft.playback.application.service;

import static com.jeeklee.loft.playback.application.service.PlaybackFixture.ADMIN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.playback.application.port.HallSeedLedger;
import com.jeeklee.loft.playback.application.port.YouTubeMetadata;
import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class HallPlaylistSeederTest {
    static class Ledger implements HallSeedLedger {
        boolean completed;
        final Map<String, String> receipts = new HashMap<>();

        @Override
        public boolean completed(String key) {
            return completed;
        }

        @Override
        public boolean attempted(String key, String id) {
            return receipts.containsKey(id);
        }

        @Override
        public void record(String key, String id, String outcome) {
            receipts.put(id, outcome);
        }

        @Override
        public void complete(String key) {
            completed = true;
        }
    }

    static class TrackingHall extends HallPlaylistService {
        final java.util.List<String> urls = new java.util.ArrayList<>();
        boolean crashAfterAdd;

        TrackingHall(PlaybackFixture f) {
            super(
                    f.engine,
                    f.uploads,
                    f.youtube,
                    url -> {
                        throw new UnsupportedOperationException();
                    },
                    new ItemIdGenerator(f.clock),
                    f.clock);
        }

        @Override
        public ItemView addYouTube(Actor admin, String url, java.util.OptionalInt duration, Runnable receipt) {
            urls.add(url);
            ItemView item = super.addYouTube(admin, url, duration, receipt);
            if (crashAfterAdd) throw new IllegalStateException("process stopped after commit");
            return item;
        }
    }

    @Test
    void usesAdminAddPathPreservesOrderSkipsBadIdsAndNeverOverwritesLaterEdits() {
        var f = new PlaybackFixture();
        var hall = new TrackingHall(f);
        var ledger = new Ledger();
        String one = f.video(60_000).substring("https://youtu.be/".length());
        String two = f.video(90_000).substring("https://youtu.be/".length());
        var seeder = new HallPlaylistSeeder(hall, ledger, () -> Optional.of(ADMIN));
        seeder.seed(List.of(one, "unavailable", two));
        assertThat(f.hall.state(ADMIN).upcoming())
                .extracting(ItemView::sourceRef)
                .containsExactly(one, two);
        assertThat(ledger.receipts).containsEntry("unavailable", "skipped");
        assertThat(hall.urls).contains("https://youtu.be/" + one);
        f.hall.state(ADMIN).upcoming().forEach(item -> f.hall.remove(ADMIN, item.id()));
        seeder.seed(List.of(one, two));
        assertThat(f.hall.state(ADMIN).upcoming()).isEmpty();
        assertThat(ledger.completed).isTrue();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void transientMetadataFailureLeavesPendingIdsAndResumesInOrder(int failedIndex) {
        var f = new PlaybackFixture();
        var ledger = new Ledger();
        List<String> ids = List.of(f.video(60_000), f.video(90_000), f.video(120_000)).stream()
                .map(url -> url.substring("https://youtu.be/".length()))
                .toList();
        var failing = new AtomicBoolean(true);
        YouTubeMetadata metadata = video -> {
            if (failing.get() && video.value().equals(ids.get(failedIndex))) {
                throw ExceptionCreator.create(PlaybackErrorCode.YOUTUBE_UNAVAILABLE);
            }
            return f.youtube.lookup(video);
        };
        var hall = new HallPlaylistService(
                f.engine,
                f.uploads,
                metadata,
                url -> new com.jeeklee.loft.playback.application.port.SoundCloudMetadata.TrackInfo(
                        "12345", url.value(), "Track", "Artist", "https://i1.sndcdn.com/art.jpg"),
                new ItemIdGenerator(f.clock),
                f.clock);
        var seeder = new HallPlaylistSeeder(hall, ledger, () -> Optional.of(ADMIN));

        seeder.seed(ids);

        assertThat(ledger.completed).isFalse();
        assertThat(ledger.receipts.keySet()).containsExactlyInAnyOrderElementsOf(ids.subList(0, failedIndex));
        assertThat(hall.state(ADMIN).upcoming())
                .extracting(ItemView::sourceRef)
                .containsExactlyElementsOf(ids.subList(0, failedIndex));
        failing.set(false);
        seeder.seed(ids);
        seeder.seed(ids);

        assertThat(hall.state(ADMIN).upcoming()).extracting(ItemView::sourceRef).containsExactlyElementsOf(ids);
        assertThat(ledger.completed).isTrue();
        assertThat(ledger.receipts.values()).hasSize(3).containsOnly("added");
    }

    @Test
    void permanentUrlPlayabilityAndDurationFailuresAreRecordedAndCompleteTheSeed() {
        var f = new PlaybackFixture();
        var ledger = new Ledger();
        String tooLong = f.video(1_200_001).substring("https://youtu.be/".length());
        List<String> ids = List.of("bad", "unavailable", tooLong);

        new HallPlaylistSeeder(f.hall, ledger, () -> Optional.of(ADMIN)).seed(ids);

        assertThat(ledger.completed).isTrue();
        assertThat(ledger.receipts.values()).hasSize(3).containsOnly("skipped");
        assertThat(f.hall.state(ADMIN).upcoming()).isEmpty();
    }

    @Test
    void noAdminLeavesTheSeedPendingForTheNextStartup() {
        var f = new PlaybackFixture();
        var ledger = new Ledger();
        new HallPlaylistSeeder(f.hall, ledger, Optional::empty).seed(List.of("abcdefghijk"));
        assertThat(ledger.completed).isFalse();
        assertThat(ledger.receipts).isEmpty();
    }

    @Test
    void resumesAfterACrashBetweenCommittedAddsWithoutDuplicates() {
        var f = new PlaybackFixture();
        var ledger = new Ledger();
        String one = f.video(60_000).substring("https://youtu.be/".length());
        String two = f.video(90_000).substring("https://youtu.be/".length());
        var crashing = new TrackingHall(f);
        crashing.crashAfterAdd = true;
        assertThatThrownBy(() ->
                        new HallPlaylistSeeder(crashing, ledger, () -> Optional.of(ADMIN)).seed(List.of(one, two)))
                .isInstanceOf(IllegalStateException.class);
        assertThat(ledger.completed).isFalse();
        new HallPlaylistSeeder(f.hall, ledger, () -> Optional.of(ADMIN)).seed(List.of(one, two));
        assertThat(f.hall.state(ADMIN).upcoming())
                .extracting(ItemView::sourceRef)
                .containsExactly(one, two);
    }
}
