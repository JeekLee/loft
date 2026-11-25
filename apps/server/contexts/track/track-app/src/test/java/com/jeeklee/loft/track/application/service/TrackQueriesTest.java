package com.jeeklee.loft.track.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.track.application.dto.MyTracks;
import com.jeeklee.loft.track.application.dto.TrackMedia;
import com.jeeklee.loft.track.application.dto.TrackReadUrl;
import com.jeeklee.loft.track.application.dto.TrackView;
import com.jeeklee.loft.track.application.support.MutableClock;
import com.jeeklee.loft.track.application.testing.FakeTrackFiles;
import com.jeeklee.loft.track.application.testing.InMemoryTrackRepository;
import com.jeeklee.loft.track.domain.model.common.MemberId;
import com.jeeklee.loft.track.domain.model.track.AudioFacts;
import com.jeeklee.loft.track.domain.model.track.Cover;
import com.jeeklee.loft.track.domain.model.track.CoverFormat;
import com.jeeklee.loft.track.domain.model.track.TrackId;
import com.jeeklee.loft.track.domain.model.track.TrackTitle;
import com.jeeklee.loft.track.domain.model.track.UploadTrack;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class TrackQueriesTest {

    private static final MemberId LUNA = new MemberId("0190a000-0000-7000-8000-0000000000aa");
    private static final MemberId MIRO = new MemberId("0190a000-0000-7000-8000-0000000000bb");
    private static final TrackId OLD = new TrackId("0190a000-0000-7000-8000-000000000001");
    private static final TrackId NEW = new TrackId("0190a000-0000-7000-8000-000000000002");

    private static final String TOKEN = "00000000000000aa";

    private final MutableClock clock = new MutableClock(Instant.parse("2026-11-05T10:00:00Z"));
    private final InMemoryTrackRepository uploads = new InMemoryTrackRepository();
    private final TrackQueries queries = new TrackQueries(uploads, new FakeTrackFiles(clock));

    @Test
    void mineIsNewestFirstWithUsage() {
        uploads.add(upload(OLD, LUNA, null, clock.instant().minusSeconds(10)));
        uploads.add(upload(NEW, LUNA, new Cover(CoverFormat.PNG, 10, TOKEN), clock.instant()));
        uploads.add(upload(new TrackId("0190a000-0000-7000-8000-000000000003"), MIRO, null, clock.instant()));

        int findsBefore = uploads.finds();
        MyTracks mine = queries.mine(LUNA);

        assertThat(mine.items()).extracting(TrackView::uploadId).containsExactly(NEW, OLD);
        assertThat(mine.usedBytes()).isEqualTo(2_000 + 10);
        assertThat(mine.limitBytes()).isEqualTo(200L * 1024 * 1024);
        assertThat(mine.items().get(0).hasCover()).isTrue();
        assertThat(queries.coverUrl(mine.items().get(0)))
                .contains(URI.create("https://store.test/covers/" + NEW + "-" + TOKEN + ".png"));
        assertThat(queries.coverUrl(mine.items().get(1))).isEmpty();
        // Review M4: signing the list's cover URLs reads no row again.
        assertThat(uploads.finds()).isEqualTo(findsBefore);
    }

    @Test
    void mediaHasHourLongUrls() {
        uploads.add(upload(OLD, LUNA, new Cover(CoverFormat.JPEG, 10, TOKEN), clock.instant()));

        TrackMedia media = queries.media(OLD).orElseThrow();

        assertThat(media.audioUrl()).isEqualTo(URI.create("https://store.test/uploads/" + LUNA + "/" + OLD + ".mp3"));
        assertThat(media.coverUrl()).isEqualTo(URI.create("https://store.test/covers/" + OLD + "-" + TOKEN + ".jpg"));
        assertThat(media.expiresAt()).isEqualTo(clock.instant().plus(Duration.ofHours(1)));
        assertThat(queries.media(NEW)).isEmpty();
    }

    @Test
    void mediaExpiresWithTheEarliestUrl() {
        uploads.add(upload(OLD, LUNA, new Cover(CoverFormat.JPEG, 10, TOKEN), clock.instant()));
        FakeTrackFiles store = new FakeTrackFiles(clock) {
            @Override
            public TrackReadUrl readUrl(String key, Duration ttl) {
                TrackReadUrl url = super.readUrl(key, ttl);
                return key.startsWith("covers/")
                        ? new TrackReadUrl(url.uri(), url.expiresAt().minusSeconds(900))
                        : url;
            }
        };

        TrackMedia media = new TrackQueries(uploads, store).media(OLD).orElseThrow();

        assertThat(media.expiresAt()).isEqualTo(clock.instant().plus(Duration.ofMinutes(45)));
    }

    private static UploadTrack upload(TrackId id, MemberId owner, Cover cover, Instant at) {
        return UploadTrack.create(id, owner, TrackTitle.of("t"), new AudioFacts(1_000, null, null), 1_000, cover, at);
    }
}
