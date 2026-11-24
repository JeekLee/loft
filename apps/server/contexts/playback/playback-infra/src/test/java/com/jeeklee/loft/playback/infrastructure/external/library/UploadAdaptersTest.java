package com.jeeklee.loft.playback.infrastructure.external.library;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.library.application.service.TrackQueries;
import com.jeeklee.loft.library.application.testing.FakeTrackFiles;
import com.jeeklee.loft.library.application.testing.InMemoryTrackRepository;
import com.jeeklee.loft.library.domain.model.track.AudioFacts;
import com.jeeklee.loft.library.domain.model.track.Cover;
import com.jeeklee.loft.library.domain.model.track.CoverFormat;
import com.jeeklee.loft.library.domain.model.track.TrackTitle;
import com.jeeklee.loft.library.domain.model.track.UploadTrack;
import com.jeeklee.loft.playback.application.port.MediaUrls.ItemMedia;
import com.jeeklee.loft.playback.application.port.UploadLookup.UploadRef;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import com.jeeklee.loft.playback.domain.model.common.UploadId;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

class UploadAdaptersTest {

    private static final String LUNA = "0190a000-0000-7000-8000-0000000000aa";
    private static final String SONG = "0190a000-0000-7000-8000-000000000001";
    private static final String PLAIN = "0190a000-0000-7000-8000-000000000002";
    private static final String GONE = "0190a000-0000-7000-8000-000000000009";

    private final Clock clock = Clock.fixed(Instant.parse("2026-11-05T10:00:00Z"), ZoneOffset.UTC);
    private final InMemoryTrackRepository uploads = new InMemoryTrackRepository();
    private final TrackQueries queries = new TrackQueries(uploads, new FakeTrackFiles(clock));
    private final LibraryTrackLookup lookup = new LibraryTrackLookup(queries);
    private final LibraryMediaUrls media = new LibraryMediaUrls(queries);

    @Test
    void anUploadIsWhatPlaybackNeedsToKnow() {
        uploads.add(upload(SONG, new Cover(CoverFormat.PNG, 10, "00000000000000aa")));
        uploads.add(upload(PLAIN, null));

        assertThat(lookup.find(new UploadId(SONG))).contains(new UploadRef(new MemberId(LUNA), "노래", 61_000, true));
        assertThat(lookup.find(new UploadId(PLAIN))).contains(new UploadRef(new MemberId(LUNA), "노래", 61_000, false));
        assertThat(lookup.find(new UploadId(GONE))).isEmpty();
        assertThat(lookup.findAll(List.of(new UploadId(SONG), new UploadId(GONE))))
                .containsOnlyKeys(new UploadId(SONG));
    }

    @Test
    void mediaCarriesTheReadUrls() {
        uploads.add(upload(SONG, new Cover(CoverFormat.PNG, 10, "00000000000000aa")));
        uploads.add(upload(PLAIN, null));

        ItemMedia song = media.forUpload(new UploadId(SONG)).orElseThrow();
        assertThat(song.audioUrl()).isEqualTo("https://store.test/uploads/" + LUNA + "/" + SONG + ".mp3");
        assertThat(song.coverUrl()).isEqualTo("https://store.test/covers/" + SONG + "-00000000000000aa.png");
        assertThat(song.encoderDelaySamples()).isEqualTo(576);
        assertThat(song.encoderPaddingSamples()).isEqualTo(1000);
        assertThat(song.expiresAt()).isEqualTo(clock.instant().plus(Duration.ofHours(1)));

        ItemMedia plain = media.forUpload(new UploadId(PLAIN)).orElseThrow();
        assertThat(plain.coverUrl()).isNull();
        assertThat(media.forUpload(new UploadId(GONE))).isEmpty();
    }

    private UploadTrack upload(String id, Cover cover) {
        return UploadTrack.create(
                new com.jeeklee.loft.library.domain.model.track.TrackId(id),
                new com.jeeklee.loft.library.domain.model.common.MemberId(LUNA),
                TrackTitle.of("노래"),
                new AudioFacts(61_000, 576, 1000),
                1_000,
                cover,
                clock.instant());
    }
}
