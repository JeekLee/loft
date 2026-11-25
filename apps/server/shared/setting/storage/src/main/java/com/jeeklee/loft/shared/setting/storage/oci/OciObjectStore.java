package com.jeeklee.loft.shared.setting.storage.oci;

import com.jeeklee.loft.shared.setting.storage.ObjectStore;
import com.jeeklee.loft.shared.setting.storage.ObjectStoreException;
import com.jeeklee.loft.shared.setting.storage.ReadUrl;
import com.jeeklee.loft.shared.setting.storage.scheduler.OciParCleanup;
import java.net.URI;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * {@link ObjectStore} on OCI Object Storage ({@code loft.storage.kind=oci}, production; M5 plan P3). The bucket stays
 * private. A read URL is an object-scoped ObjectRead pre-authenticated request (PAR) that lives {@code ttl} (1 h from
 * {@code TrackQueries}); while a key's PAR has at least {@link #REUSE_MIN_LEFT} left it is handed out again instead of
 * making a new one, so a busy song does not create a PAR per listener. {@link #deleteExpiredPars()} (daily, {@link
 * OciParCleanup}) removes expired PARs named {@link #PAR_NAME_PREFIX} and nothing else.
 *
 * <p>URLs are absolute on the namespace host ({@code https://<ns>.objectstorage.<region>.oci.customer-oci.com}). That
 * host answers GET, Range GET and the CORS preflight with {@code Access-Control-Allow-Origin: *} (measured in P3), so
 * the web plays them directly with {@code crossorigin="anonymous"} and the CSP names exactly this origin.
 */
@Slf4j
@RequiredArgsConstructor
public class OciObjectStore implements ObjectStore {

    private static final String UUID = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";
    private static final Pattern UPLOAD_KEY = Pattern.compile(
            "uploads/" + UUID + "/" + UUID + "\\.mp3|covers/" + UUID + "-[0-9a-f]{16}\\.(?:jpg|png|webp)");

    static final String PAR_NAME_PREFIX = "loft-media-";
    static final Duration REUSE_MIN_LEFT = Duration.ofMinutes(15);

    private final OciStorageClient ociStorageClient;
    private final URI URI;
    private final Clock clock;
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();

    private record Cached(String parId, ReadUrl url) {}

    public URI endpoint() {
        return URI;
    }

    int cachedUrls() {
        return cache.size();
    }

    @Override
    public void put(String key, Path file, String contentType) {
        requireUploadKey(key);
        try {
            ociStorageClient.putObject(key, file, contentType);
        } catch (RuntimeException e) {
            throw new ObjectStoreException("Could not store " + key, e);
        }
    }

    @Override
    public byte[] read(String key) {
        requireUploadKey(key);
        try {
            return ociStorageClient.readObject(key);
        } catch (RuntimeException e) {
            throw new ObjectStoreException("Could not read image", e);
        }
    }

    @Override
    public void delete(String key) {
        requireUploadKey(key);
        try {
            ociStorageClient.deleteObject(key);
        } catch (RuntimeException e) {
            throw new ObjectStoreException("Could not delete " + key, e);
        }
        Cached gone = cache.remove(key);
        if (gone != null) {
            try {
                ociStorageClient.deletePar(gone.parId());
            } catch (RuntimeException e) {
                // The object is gone, so the PAR reads nothing; the daily cleanup removes it once it expires.
                log.warn("Could not delete the read PAR of deleted object {}: {}", key, e.toString());
            }
        }
    }

    @Override
    public ReadUrl readUrl(String key, Duration ttl) {
        requireUploadKey(key);
        Instant now = clock.instant();
        Cached cached = cache.get(key);
        if (cached != null && !cached.url().expiresAt().isBefore(now.plus(REUSE_MIN_LEFT))) {
            return cached.url();
        }
        // Two concurrent misses may both create a PAR; both work and the cleanup removes the spare after expiry.
        Instant expiresAt = now.plus(ttl);
        OciStorageClient.CreatedPar par;
        try {
            par = ociStorageClient.createObjectReadPar(parName(now), key, expiresAt);
        } catch (RuntimeException e) {
            throw new ObjectStoreException("Could not create a read URL for " + key, e);
        }
        ReadUrl url = new ReadUrl(URI.create(URI + par.accessUri()), expiresAt);
        cache.put(key, new Cached(par.id(), url));
        return url;
    }

    /** Deletes expired {@code loft-media-} PARs (and forgets expired cache entries); returns how many were deleted. */
    public int deleteExpiredPars() {
        Instant now = clock.instant();
        cache.values().removeIf(c -> !c.url().expiresAt().isAfter(now));
        int deleted = 0;
        for (OciStorageClient.ParSummary par : ociStorageClient.listPars(PAR_NAME_PREFIX)) {
            if (!par.name().startsWith(PAR_NAME_PREFIX) || par.expiresAt().isAfter(now)) {
                continue;
            }
            try {
                ociStorageClient.deletePar(par.id());
                deleted++;
            } catch (RuntimeException e) {
                log.warn("Could not delete expired PAR {}: {}", par.name(), e.toString());
            }
        }
        return deleted;
    }

    /**
     * Only the shapes upload writes ({@code uploads/<owner>/<id>.mp3}, {@code covers/<id>-<token>.<ext>}), like the
     * local store: a bug elsewhere can never write, delete or expose another object in the bucket.
     */
    private static void requireUploadKey(String key) {
        if (!UPLOAD_KEY.matcher(key).matches() && !key.matches("door-photos/[0-9a-f-]{36}/[1-9][0-9]*\\.png")) {
            throw new ObjectStoreException("Not an upload object key: " + key);
        }
    }

    private static String parName(Instant now) {
        // Not secret and not unique by contract; the time and a random part only make listings readable.
        return PAR_NAME_PREFIX + now.getEpochSecond() + "-"
                + Long.toHexString(ThreadLocalRandom.current().nextLong());
    }
}
