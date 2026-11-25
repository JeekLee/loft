package com.jeeklee.loft.track.api.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.track.api.response.MyUploadsResponse;
import com.jeeklee.loft.track.api.response.UploadResponse;
import com.jeeklee.loft.track.application.dto.TrackReadUrl;
import com.jeeklee.loft.track.application.exception.TrackFileException;
import com.jeeklee.loft.track.application.service.TrackIdGenerator;
import com.jeeklee.loft.track.application.service.TrackQueries;
import com.jeeklee.loft.track.application.service.TrackService;
import com.jeeklee.loft.track.application.testing.FakeTrackFiles;
import com.jeeklee.loft.track.application.testing.InMemoryTrackRepository;
import com.jeeklee.loft.track.application.testing.Mp3Fixtures;
import com.jeeklee.loft.track.application.testing.StubMp3Probe;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.SplittableRandom;
import java.util.function.Predicate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;

/**
 * Review I2: once a write has committed, a store that cannot sign a cover URL must not turn the answer into an error
 * (the client would retry and upload twice); the list degrades per item instead of failing as a whole.
 */
class UploadControllerTest {

    private static final String LUNA = "0190a000-0000-7000-8000-0000000000aa";

    @TempDir
    Path staging;

    private final Clock clock = Clock.fixed(Instant.parse("2026-11-05T10:00:00Z"), ZoneOffset.UTC);
    private final InMemoryTrackRepository uploads = new InMemoryTrackRepository();
    private Predicate<String> unsignable = key -> false;
    private UploadController controller;

    @BeforeEach
    void setUp() {
        FakeTrackFiles store = new FakeTrackFiles(clock) {
            @Override
            public TrackReadUrl readUrl(String key, Duration ttl) {
                if (unsignable.test(key)) {
                    throw new TrackFileException("PAR creation failed (test)");
                }
                return super.readUrl(key, ttl);
            }
        };
        ApplicationEventPublisher events = event -> {};
        TrackService service = new TrackService(
                uploads,
                new com.jeeklee.loft.track.application.testing.InMemoryTrackObjectRemovals(uploads, store),
                store,
                new StubMp3Probe(),
                new TrackIdGenerator(clock, new SplittableRandom(3)),
                clock,
                com.jeeklee.loft.track.application.testing.UploadTransactionsFixture.create(
                        uploads,
                        new com.jeeklee.loft.track.application.testing.InMemoryTrackWriteJournal(),
                        events,
                        clock),
                staging);
        controller = new UploadController(new com.jeeklee.loft.track.application.service.UploadRequests(
                service, new TrackQueries(uploads, store)));
    }

    @Test
    void aStoredUploadIsAnsweredEvenWhenItsCoverUrlCannotBeSigned() {
        unsignable = key -> key.startsWith("covers/");

        ResponseEntity<UploadResponse> created =
                controller.createUpload(LUNA, mp3(), null, new MockMultipartFile("cover", Mp3Fixtures.png(100)));

        assertThat(created.getStatusCode().value()).isEqualTo(201);
        UploadResponse body = created.getBody();
        assertThat(body).isNotNull();
        assertThat(body.hasCover()).isTrue();
        assertThat(body.coverUrl()).isNull();
        assertThat(uploads.byOwner(new com.jeeklee.loft.track.domain.model.common.MemberId(LUNA)))
                .hasSize(1);

        UploadResponse replaced =
                controller.replaceUploadCover(LUNA, body.id(), new MockMultipartFile("cover", Mp3Fixtures.jpeg(50)));
        assertThat(replaced.hasCover()).isTrue();
        assertThat(replaced.coverUrl()).isNull();
    }

    @Test
    void oneUnsignableCoverDoesNotFailTheList() {
        UploadResponse broken = controller
                .createUpload(LUNA, mp3(), null, new MockMultipartFile("cover", Mp3Fixtures.png(100)))
                .getBody();
        UploadResponse fine = controller
                .createUpload(LUNA, mp3(), null, new MockMultipartFile("cover", Mp3Fixtures.png(100)))
                .getBody();
        assertThat(broken).isNotNull();
        assertThat(fine).isNotNull();
        String brokenId = broken.id();
        unsignable = key -> key.startsWith("covers/" + brokenId);

        MyUploadsResponse mine = controller.listMyUploads(LUNA);

        assertThat(mine.items()).hasSize(2);
        assertThat(mine.items())
                .filteredOn(item -> item.id().equals(brokenId))
                .singleElement()
                .satisfies(item -> assertThat(item.coverUrl()).isNull());
        assertThat(mine.items())
                .filteredOn(item -> item.id().equals(fine.id()))
                .singleElement()
                .satisfies(item -> assertThat(item.coverUrl()).startsWith("https://store.test/covers/"));
    }

    private static MockMultipartFile mp3() {
        return new MockMultipartFile("file", "song.mp3", "audio/mpeg", Mp3Fixtures.cbr(10));
    }
}
