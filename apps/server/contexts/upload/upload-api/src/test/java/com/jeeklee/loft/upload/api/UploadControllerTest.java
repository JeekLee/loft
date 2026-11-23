package com.jeeklee.loft.upload.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.upload.api.response.MyUploadsResponse;
import com.jeeklee.loft.upload.api.response.UploadResponse;
import com.jeeklee.loft.upload.application.port.ObjectStoreException;
import com.jeeklee.loft.upload.application.port.ReadUrl;
import com.jeeklee.loft.upload.application.service.UploadIdGenerator;
import com.jeeklee.loft.upload.application.service.UploadQueries;
import com.jeeklee.loft.upload.application.service.UploadService;
import com.jeeklee.loft.upload.application.testing.FakeObjectStore;
import com.jeeklee.loft.upload.application.testing.InMemoryUploadRepository;
import com.jeeklee.loft.upload.application.testing.Mp3Fixtures;
import com.jeeklee.loft.upload.application.testing.StubMp3Probe;
import java.nio.file.Path;
import java.security.Principal;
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
import org.springframework.transaction.support.TransactionOperations;

/**
 * Review I2: once a write has committed, a store that cannot sign a cover URL must not turn the answer into an error
 * (the client would retry and upload twice); the list degrades per item instead of failing as a whole.
 */
class UploadControllerTest {

    private static final Principal LUNA = () -> "0190a000-0000-7000-8000-0000000000aa";

    @TempDir
    Path staging;

    private final Clock clock = Clock.fixed(Instant.parse("2026-11-05T10:00:00Z"), ZoneOffset.UTC);
    private final InMemoryUploadRepository uploads = new InMemoryUploadRepository();
    private Predicate<String> unsignable = key -> false;
    private UploadController controller;

    @BeforeEach
    void setUp() {
        FakeObjectStore store = new FakeObjectStore(clock) {
            @Override
            public ReadUrl readUrl(String key, Duration ttl) {
                if (unsignable.test(key)) {
                    throw new ObjectStoreException("PAR creation failed (test)");
                }
                return super.readUrl(key, ttl);
            }
        };
        ApplicationEventPublisher events = event -> {};
        UploadService service = new UploadService(
                uploads,
                new com.jeeklee.loft.upload.application.testing.InMemoryObjectRemovals(uploads, store),
                store,
                new com.jeeklee.loft.upload.application.testing.InMemoryObjectWriteJournal(),
                new StubMp3Probe(),
                new UploadIdGenerator(clock, new SplittableRandom(3)),
                events,
                clock,
                TransactionOperations.withoutTransaction(),
                staging);
        controller = new UploadController(service, new UploadQueries(uploads, store));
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
        assertThat(uploads.byOwner(new com.jeeklee.loft.upload.domain.model.common.MemberId(LUNA.getName())))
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
