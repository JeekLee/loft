package com.jeeklee.loft.shared.setting.storage.local;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.shared.setting.storage.ReadUrl;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LocalObjectStoreTest {

    private static final String KEY =
            "uploads/0190a000-0000-7000-8000-0000000000aa/0190a000-0000-7000-8000-000000000001.mp3";

    private static final String COVER = "covers/0190a000-0000-7000-8000-000000000001-0123456789abcdef.png";

    @TempDir
    Path root;

    @TempDir
    Path source;

    private final TestClock clock = new TestClock(Instant.parse("2026-11-05T10:00:00Z"));

    @Test
    void smallDoorImagesRoundTripAndReadsAreBounded() throws IOException {
        var store = new LocalObjectStore(
                root.toAbsolutePath().normalize(),
                new javax.crypto.spec.SecretKeySpec(
                        "secret".getBytes(StandardCharsets.UTF_8).clone(), "HmacSHA256"),
                clock);
        String key = "door-photos/0190a000-0000-7000-8000-000000000001/7.png";
        store.put(key, file("PNG bytes"), "image/png");
        assertThat(store.read(key)).isEqualTo("PNG bytes".getBytes(StandardCharsets.UTF_8));
        store.put(key, file("x".repeat(65536)), "image/png");
        assertThat(store.read(key)).hasSize(65536);
        store.put(key, file("x".repeat(65537)), "image/png");
        assertThatThrownBy(() -> store.read(key)).hasMessageContaining("large");
        store.delete(key);
        assertThatThrownBy(() -> store.read(key)).hasMessageContaining("read");
        assertThatThrownBy(() -> store.read("door-photos/../../private/7.png"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void storesReadsAndSignsObjects() throws IOException {
        LocalObjectStore store = new LocalObjectStore(
                root.toAbsolutePath().normalize(),
                new javax.crypto.spec.SecretKeySpec(
                        "secret-one".getBytes(StandardCharsets.UTF_8).clone(), "HmacSHA256"),
                clock);
        store.put(KEY, file("mp3 bytes"), "audio/mpeg");

        ReadUrl url = store.readUrl(KEY, Duration.ofHours(1));

        assertThat(url.uri().getPath()).isEqualTo("/api/storage/local/" + KEY);
        assertThat(url.expiresAt()).isEqualTo(clock.instant().plus(Duration.ofHours(1)));
        Map<String, String> query = query(url.uri());
        LocalObject object = store.open(KEY, Long.parseLong(query.get("exp")), query.get("sig"))
                .orElseThrow();
        assertThat(object.contentType()).isEqualTo("audio/mpeg");
        assertThat(Files.readString(object.file())).isEqualTo("mp3 bytes");
    }

    @Test
    void anExpiredUrlIsForbidden() throws IOException {
        LocalObjectStore store = new LocalObjectStore(
                root.toAbsolutePath().normalize(),
                new javax.crypto.spec.SecretKeySpec(
                        "secret-one".getBytes(StandardCharsets.UTF_8).clone(), "HmacSHA256"),
                clock);
        store.put(KEY, file("x"), "audio/mpeg");
        Map<String, String> query =
                query(store.readUrl(KEY, Duration.ofHours(1)).uri());
        long exp = Long.parseLong(query.get("exp"));

        clock.advance(Duration.ofHours(1));
        assertThat(store.open(KEY, exp, query.get("sig"))).isPresent();
        clock.advance(Duration.ofMillis(1));
        assertForbidden(() -> store.open(KEY, exp, query.get("sig")));
    }

    @Test
    void aForgedOrMovedSignatureIsForbidden() throws IOException {
        LocalObjectStore store = new LocalObjectStore(
                root.toAbsolutePath().normalize(),
                new javax.crypto.spec.SecretKeySpec(
                        "secret-one".getBytes(StandardCharsets.UTF_8).clone(), "HmacSHA256"),
                clock);
        store.put(KEY, file("x"), "audio/mpeg");
        Map<String, String> query =
                query(store.readUrl(KEY, Duration.ofHours(1)).uri());
        long exp = Long.parseLong(query.get("exp"));

        assertForbidden(() -> store.open(KEY, exp, "AAAA" + query.get("sig").substring(4)));
        assertForbidden(() -> store.open(KEY, exp + 3600, query.get("sig")));
        assertForbidden(() -> store.open(KEY.replace("01.mp3", "02.mp3"), exp, query.get("sig")));
        assertForbidden(() -> store.open(KEY, exp, ""));
        // Another boot's secret signs differently.
        LocalObjectStore other = new LocalObjectStore(
                root.toAbsolutePath().normalize(),
                new javax.crypto.spec.SecretKeySpec(
                        "secret-two".getBytes(StandardCharsets.UTF_8).clone(), "HmacSHA256"),
                clock);
        assertForbidden(() -> other.open(KEY, exp, query.get("sig")));
    }

    @Test
    void keysOutsideTheStoreAreRefused() throws IOException {
        LocalObjectStore store = new LocalObjectStore(
                root.toAbsolutePath().normalize(),
                new javax.crypto.spec.SecretKeySpec(
                        "s".getBytes(StandardCharsets.UTF_8).clone(), "HmacSHA256"),
                clock);

        assertThatThrownBy(() -> store.put("../escape.mp3", file("x"), "audio/mpeg"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> store.put("uploads/../../escape.mp3", file("x"), "audio/mpeg"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> store.put("/etc/passwd", file("x"), "audio/mpeg"))
                .isInstanceOf(IllegalArgumentException.class);
        assertForbidden(() -> store.open("../escape.mp3", clock.instant().getEpochSecond() + 10, "x"));
        // A reused-shape cover key without its token is not a storage key.
        assertThatThrownBy(() -> store.put("covers/0190a000-0000-7000-8000-000000000001.png", file("x"), "image/png"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void deleteIsIdempotentAndAMissingObjectIsEmpty() throws IOException {
        LocalObjectStore store = new LocalObjectStore(
                root.toAbsolutePath().normalize(),
                new javax.crypto.spec.SecretKeySpec(
                        "s".getBytes(StandardCharsets.UTF_8).clone(), "HmacSHA256"),
                clock);
        store.put(COVER, file("png"), "image/png");
        Map<String, String> query =
                query(store.readUrl(COVER, Duration.ofHours(1)).uri());

        store.delete(COVER);
        store.delete(COVER);

        assertThat(store.open(COVER, Long.parseLong(query.get("exp")), query.get("sig")))
                .isEmpty();
    }

    private Path file(String content) throws IOException {
        Path file = Files.createTempFile(source, "src-", ".bin");
        Files.writeString(file, content);
        return file;
    }

    private static Map<String, String> query(URI uri) {
        Map<String, String> params = new LinkedHashMap<>();
        for (String pair : java.util.regex.Pattern.compile("&")
                .splitAsStream(uri.getRawQuery())
                .toList()) {
            int eq = pair.indexOf('=');
            params.put(pair.substring(0, eq), pair.substring(eq + 1));
        }
        return params;
    }

    private static void assertForbidden(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOf(AbstractException.class)
                .extracting(e -> ((AbstractException) e).errorCode().getCode())
                .isEqualTo("COM-403");
    }

    private static final class TestClock extends Clock {

        private Instant now;

        TestClock(Instant now) {
            this.now = now;
        }

        void advance(Duration step) {
            now = now.plus(step);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
