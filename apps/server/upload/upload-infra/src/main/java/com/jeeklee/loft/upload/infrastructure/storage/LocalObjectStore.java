package com.jeeklee.loft.upload.infrastructure.storage;

import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.upload.application.port.LocalObject;
import com.jeeklee.loft.upload.application.port.ObjectStore;
import com.jeeklee.loft.upload.application.port.ObjectStoreException;
import com.jeeklee.loft.upload.application.port.ReadUrl;
import com.jeeklee.loft.upload.application.port.SignedLocalObjects;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * {@link ObjectStore} on the local disk ({@code loft.storage.kind=local}, the default: development, tests, e2e). Read
 * URLs are same-origin {@code /api/storage/local/<key>?exp=<unix seconds>&sig=<HMAC-SHA256(key \n exp), base64url>};
 * the secret is {@code loft.storage.local.secret}, or random per boot (then URLs die with the process, which only
 * makes a client ask for fresh ones).
 *
 * <p>Only the two key shapes upload writes are accepted ({@code uploads/<owner>/<id>.mp3}, {@code
 * covers/<id>-<token>.<jpg|png|webp>}), so a key can never leave the storage directory.
 */
public class LocalObjectStore implements ObjectStore, SignedLocalObjects {

    static final String URL_PREFIX = "/api/storage/local/";

    private static final String UUID = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";
    private static final Pattern KEY = Pattern.compile("(uploads/" + UUID + "/" + UUID + "\\.mp3|covers/" + UUID
            + "-[0-9a-f]{16}\\.(jpg|png|webp)|door-photos/" + UUID + "/[1-9][0-9]*\\.png)");
    private static final String HMAC = "HmacSHA256";

    private final Path root;
    private final SecretKeySpec secret;
    private final Clock clock;

    public LocalObjectStore(Path root, byte[] secret, Clock clock) {
        this.root = root.toAbsolutePath().normalize();
        this.secret = new SecretKeySpec(secret.clone(), HMAC);
        this.clock = clock;
    }

    @Override
    public void put(String key, Path file, String contentType) {
        Path target = resolve(key);
        try {
            Files.createDirectories(target.getParent());
            Path partial = Files.createTempFile(target.getParent(), ".put-", ".part");
            try {
                Files.copy(file, partial, StandardCopyOption.REPLACE_EXISTING);
                Files.move(partial, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } finally {
                Files.deleteIfExists(partial);
            }
        } catch (IOException e) {
            throw new ObjectStoreException("Could not store " + key, e);
        }
    }

    @Override
    public byte[] read(String key) {
        try (var input = Files.newInputStream(resolve(key))) {
            byte[] bytes = input.readNBytes(ObjectStore.MAX_IMAGE_BYTES + 1);
            if (bytes.length > ObjectStore.MAX_IMAGE_BYTES) throw new ObjectStoreException("Image too large");
            return bytes;
        } catch (IOException e) {
            throw new ObjectStoreException("Could not read image", e);
        }
    }

    @Override
    public void delete(String key) {
        try {
            Files.deleteIfExists(resolve(key));
        } catch (IOException e) {
            throw new ObjectStoreException("Could not delete " + key, e);
        }
    }

    @Override
    public ReadUrl readUrl(String key, Duration ttl) {
        resolve(key);
        long expires = clock.instant().plus(ttl).getEpochSecond();
        URI uri = URI.create(URL_PREFIX + key + "?exp=" + expires + "&sig=" + sign(key, expires));
        return new ReadUrl(uri, Instant.ofEpochSecond(expires));
    }

    @Override
    public Optional<LocalObject> open(String key, long expires, String signature) {
        if (!KEY.matcher(key).matches()) {
            throw forbidden();
        }
        byte[] expected = sign(key, expires).getBytes(StandardCharsets.US_ASCII);
        if (!MessageDigest.isEqual(expected, signature.getBytes(StandardCharsets.US_ASCII))) {
            throw forbidden();
        }
        if (clock.instant().isAfter(Instant.ofEpochSecond(expires))) {
            throw forbidden();
        }
        Path file = resolve(key);
        if (!Files.isRegularFile(file)) {
            return Optional.empty();
        }
        return Optional.of(new LocalObject(file, contentType(key)));
    }

    private Path resolve(String key) {
        if (!KEY.matcher(key).matches()) {
            throw new IllegalArgumentException("Not a storage key");
        }
        Path target = root.resolve(key).normalize();
        if (!target.startsWith(root)) {
            throw new IllegalArgumentException("Not a storage key");
        }
        return target;
    }

    private String sign(String key, long expires) {
        try {
            Mac mac = Mac.getInstance(HMAC);
            mac.init(secret);
            byte[] digest = mac.doFinal((key + "\n" + expires).getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 is unavailable", e);
        }
    }

    private static String contentType(String key) {
        if (key.endsWith(".mp3")) {
            return "audio/mpeg";
        }
        if (key.endsWith(".png")) {
            return "image/png";
        }
        if (key.endsWith(".webp")) {
            return "image/webp";
        }
        return "image/jpeg";
    }

    private static RuntimeException forbidden() {
        return ExceptionCreator.create(CommonErrorCode.FORBIDDEN);
    }
}
