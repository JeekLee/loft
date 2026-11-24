package com.jeeklee.loft.track.application.port;

import com.jeeklee.loft.track.application.dto.TrackReadUrl;
import com.jeeklee.loft.track.application.exception.TrackFileException;
import java.nio.file.Path;
import java.time.Duration;

/**
 * Where upload objects (mp3s, covers) live (M5 plan P2/P3): a private bucket in production (OCI Object Storage, P3),
 * a local directory in development and tests ({@code loft.storage.kind=local}, the default). Nothing is ever public:
 * browsers read through short-lived URLs from {@link #readUrl}.
 *
 * <p>Every method may throw {@link TrackFileException} when the store cannot be reached or refuses the call.
 */
public interface TrackFiles {
    int MAX_IMAGE_BYTES = 64 * 1024;

    /** Stores {@code file} under {@code key}, replacing what was there. */
    void put(String key, Path file, String contentType);

    /** Reads a small object. Implementations bound this to 64 KB plus one byte. */
    default byte[] read(String key) {
        throw new TrackFileException("Byte reads unavailable");
    }

    /** Removes {@code key}; removing a key that does not exist succeeds. */
    void delete(String key);

    /** A URL that lets anyone holding it read {@code key} until it expires (at most {@code ttl} from now). */
    TrackReadUrl readUrl(String key, Duration ttl);
}
