package com.jeeklee.loft.upload.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.upload.application.port.ReadUrl;
import com.jeeklee.loft.upload.application.support.MutableClock;
import com.jeeklee.loft.upload.application.testing.FakeObjectStore;
import com.jeeklee.loft.upload.application.testing.InMemoryUploadRepository;
import com.jeeklee.loft.upload.domain.model.AudioFacts;
import com.jeeklee.loft.upload.domain.model.Cover;
import com.jeeklee.loft.upload.domain.model.CoverFormat;
import com.jeeklee.loft.upload.domain.model.Lyrics;
import com.jeeklee.loft.upload.domain.model.LyricsKind;
import com.jeeklee.loft.upload.domain.model.MemberId;
import com.jeeklee.loft.upload.domain.model.Upload;
import com.jeeklee.loft.upload.domain.model.UploadId;
import com.jeeklee.loft.upload.domain.model.UploadTitle;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class UploadQueriesTest {

    private static final MemberId LUNA = new MemberId("0190a000-0000-7000-8000-0000000000aa");
    private static final MemberId MIRO = new MemberId("0190a000-0000-7000-8000-0000000000bb");
    private static final UploadId OLD = new UploadId("0190a000-0000-7000-8000-000000000001");
    private static final UploadId NEW = new UploadId("0190a000-0000-7000-8000-000000000002");

    private static final String TOKEN = "00000000000000aa";

    private final MutableClock clock = new MutableClock(Instant.parse("2026-11-05T10:00:00Z"));
    private final InMemoryUploadRepository uploads = new InMemoryUploadRepository();
    private final UploadQueries queries = new UploadQueries(uploads, new FakeObjectStore(clock));

    @Test
    void mineIsNewestFirstWithUsage() {
        uploads.add(upload(OLD, LUNA, null, Lyrics.none(), clock.instant().minusSeconds(10)));
        uploads.add(upload(NEW, LUNA, new Cover(CoverFormat.PNG, 10, TOKEN), Lyrics.none(), clock.instant()));
        uploads.add(upload(
                new UploadId("0190a000-0000-7000-8000-000000000003"), MIRO, null, Lyrics.none(), clock.instant()));

        int findsBefore = uploads.finds();
        MyUploads mine = queries.mine(LUNA);

        assertThat(mine.items()).extracting(UploadView::uploadId).containsExactly(NEW, OLD);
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
    void mediaHasHourLongUrlsAndTheLyrics() {
        uploads.add(upload(
                OLD, LUNA, new Cover(CoverFormat.JPEG, 10, TOKEN), Lyrics.of("[00:01]a", null), clock.instant()));

        UploadMedia media = queries.media(OLD).orElseThrow();

        assertThat(media.audioUrl()).isEqualTo(URI.create("https://store.test/uploads/" + LUNA + "/" + OLD + ".mp3"));
        assertThat(media.coverUrl()).contains(URI.create("https://store.test/covers/" + OLD + "-" + TOKEN + ".jpg"));
        assertThat(media.lyrics()).isEqualTo("[00:01]a");
        assertThat(media.lyricsKind()).isEqualTo(LyricsKind.LRC);
        assertThat(media.expiresAt()).isEqualTo(clock.instant().plus(Duration.ofHours(1)));
        assertThat(queries.media(NEW)).isEmpty();
    }

    @Test
    void mediaExpiresWithTheEarliestUrl() {
        uploads.add(upload(OLD, LUNA, new Cover(CoverFormat.JPEG, 10, TOKEN), Lyrics.none(), clock.instant()));
        FakeObjectStore store = new FakeObjectStore(clock) {
            @Override
            public ReadUrl readUrl(String key, Duration ttl) {
                ReadUrl url = super.readUrl(key, ttl);
                return key.startsWith("covers/")
                        ? new ReadUrl(url.uri(), url.expiresAt().minusSeconds(900))
                        : url;
            }
        };

        UploadMedia media = new UploadQueries(uploads, store).media(OLD).orElseThrow();

        assertThat(media.expiresAt()).isEqualTo(clock.instant().plus(Duration.ofMinutes(45)));
    }

    @Test
    void lyricsAreTheOwnersOnly() {
        uploads.add(upload(OLD, LUNA, null, Lyrics.of("words", null), clock.instant()));

        assertThat(queries.lyrics(LUNA, OLD)).isEqualTo(new UploadLyrics("words", LyricsKind.TEXT));
        assertThatThrownBy(() -> queries.lyrics(MIRO, OLD))
                .isInstanceOf(AbstractException.class)
                .hasMessageStartingWith("UPL-004");
    }

    private static Upload upload(UploadId id, MemberId owner, Cover cover, Lyrics lyrics, Instant at) {
        return Upload.create(
                id, owner, UploadTitle.of("t"), new AudioFacts(1_000, null, null), 1_000, lyrics, cover, at);
    }
}
