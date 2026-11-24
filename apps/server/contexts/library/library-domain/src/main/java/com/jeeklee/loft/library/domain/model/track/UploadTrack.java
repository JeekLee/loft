package com.jeeklee.loft.library.domain.model.track;

import com.jeeklee.loft.library.domain.model.common.MemberId;
import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * One mp3 a person uploaded, with its title and optional cover (M5 P2). The audio itself never changes; the
 * title and cover can. Objects live in the object store under {@link #audioKey()} and {@link #coverKey()}.
 *
 * @param sizeBytes the mp3's size in bytes (1 to {@value TrackLimits#MAX_MP3_BYTES})
 * @param cover the stored cover, or null when there is none
 */
@CheckReturnValue
public record UploadTrack(
        TrackId id,
        MemberId owner,
        TrackTitle uploadTitle,
        AudioFacts audio,
        long sizeBytes,
        @Nullable Cover cover,
        Instant createdAt)
        implements Track {

    public UploadTrack {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(uploadTitle, "title");
        Objects.requireNonNull(audio, "audio");
        Objects.requireNonNull(createdAt, "createdAt");
        if (sizeBytes < 1 || sizeBytes > TrackLimits.MAX_MP3_BYTES) {
            throw new IllegalArgumentException("sizeBytes out of range");
        }
    }

    private static final String UUID = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";
    private static final Pattern KEY = Pattern.compile(
            "uploads/" + UUID + "/(" + UUID + ")\\.mp3|covers/(" + UUID + ")-[0-9a-f]{16}\\.(?:jpg|png|webp)");

    /** A new upload; {@code createdAt} is cut to microseconds (what {@code timestamptz} keeps). */
    public static UploadTrack create(
            TrackId id,
            MemberId owner,
            TrackTitle title,
            AudioFacts audio,
            long sizeBytes,
            @Nullable Cover cover,
            Instant now) {
        return new UploadTrack(id, owner, title, audio, sizeBytes, cover, now.truncatedTo(ChronoUnit.MICROS));
    }

    public UploadTrack rename(TrackTitle newTitle) {
        return new UploadTrack(id, owner, newTitle, audio, sizeBytes, cover, createdAt);
    }

    public UploadTrack replaceCover(Cover newCover) {
        return new UploadTrack(id, owner, uploadTitle, audio, sizeBytes, newCover, createdAt);
    }

    public String title() {
        return uploadTitle.value();
    }

    public @Nullable String artist() {
        return null;
    }

    public @Nullable String artworkUrl() {
        return null;
    }

    public boolean ownedBy(MemberId someone) {
        return owner.equals(someone);
    }

    /** What this upload counts against its owner's quota: the mp3 and the cover. */
    public long storedBytes() {
        return sizeBytes + (cover == null ? 0 : cover.sizeBytes());
    }

    public long durationMs() {
        return audio.durationMs();
    }

    /** {@code uploads/<ownerId>/<uploadId>.mp3}. */
    public String audioKey() {
        return "uploads/" + owner.value() + "/" + id.value() + ".mp3";
    }

    /** {@code covers/<uploadId>-<token>.<ext>} when there is a cover. */
    public Optional<String> coverKey() {
        return cover == null ? Optional.empty() : Optional.of(cover.key(id));
    }

    /** Every stored object of this upload: the mp3, then the cover if any. */
    public List<String> objectKeys() {
        List<String> keys = new ArrayList<>(2);
        keys.add(audioKey());
        coverKey().ifPresent(keys::add);
        return List.copyOf(keys);
    }

    /**
     * The upload an object key belongs to ({@code uploads/<owner>/<id>.mp3} or {@code covers/<id>-<token>.<ext>}), or
     * empty for a key of neither shape.
     */
    public static Optional<TrackId> trackOf(String key) {
        Matcher matcher = KEY.matcher(key);
        if (!matcher.matches()) {
            return Optional.empty();
        }
        String id = matcher.group(1) != null ? matcher.group(1) : matcher.group(2);
        return Optional.of(new TrackId(id));
    }
}
