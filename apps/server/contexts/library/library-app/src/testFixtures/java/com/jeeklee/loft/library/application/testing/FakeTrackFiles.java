package com.jeeklee.loft.library.application.testing;

import com.jeeklee.loft.library.application.port.TrackFileException;
import com.jeeklee.loft.library.application.port.TrackFiles;
import com.jeeklee.loft.library.application.port.TrackReadUrl;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/** {@link TrackFiles} in memory; {@link #failPuts}/{@link #failDeletes} make it refuse like an unreachable store. */
public class FakeTrackFiles implements TrackFiles {

    private final Map<String, byte[]> objects = new LinkedHashMap<>();
    private final Map<String, String> contentTypes = new LinkedHashMap<>();
    private final Clock clock;
    private boolean failPuts;
    private boolean failDeletes;

    public FakeTrackFiles(Clock clock) {
        this.clock = clock;
    }

    @Override
    public void put(String key, Path file, String contentType) {
        if (failPuts) {
            throw new TrackFileException("put refused (test)");
        }
        try {
            objects.put(key, Files.readAllBytes(file));
            contentTypes.put(key, contentType);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void delete(String key) {
        if (failDeletes) {
            throw new TrackFileException("delete refused (test)");
        }
        objects.remove(key);
        contentTypes.remove(key);
    }

    @Override
    public TrackReadUrl readUrl(String key, Duration ttl) {
        return new TrackReadUrl(
                URI.create("https://store.test/" + key), clock.instant().plus(ttl));
    }

    public void failPuts(boolean fail) {
        this.failPuts = fail;
    }

    public void failDeletes(boolean fail) {
        this.failDeletes = fail;
    }

    public Map<String, byte[]> objects() {
        return Map.copyOf(objects);
    }

    public String contentType(String key) {
        return contentTypes.get(key);
    }
}
