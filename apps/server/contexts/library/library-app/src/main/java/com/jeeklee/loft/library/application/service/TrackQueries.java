package com.jeeklee.loft.library.application.service;

import com.jeeklee.loft.library.application.port.TrackFileException;
import com.jeeklee.loft.library.application.port.TrackFiles;
import com.jeeklee.loft.library.application.port.TrackReadUrl;
import com.jeeklee.loft.library.application.repository.TrackRepository;
import com.jeeklee.loft.library.domain.exception.TrackErrorCode;
import com.jeeklee.loft.library.domain.model.common.MemberId;
import com.jeeklee.loft.library.domain.model.track.TrackId;
import com.jeeklee.loft.library.domain.model.track.TrackLimits;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** Reads of the upload library: my uploads, one upload, its media URLs. */
@Service
public class TrackQueries {

    /** How long a media read URL lives (ruling R8: 1 hour). */
    public static final Duration MEDIA_URL_TTL = Duration.ofHours(1);

    private final TrackRepository uploads;
    private final TrackFiles objects;

    public TrackQueries(TrackRepository uploads, TrackFiles objects) {
        this.uploads = uploads;
        this.objects = objects;
    }

    /** {@code owner}'s uploads, newest first, and their storage use. */
    public MyTracks mine(MemberId owner) {
        return new MyTracks(
                uploads.byOwner(owner).stream().map(TrackView::of).toList(),
                uploads.usedBytes(owner),
                TrackLimits.QUOTA_BYTES);
    }

    /** Any upload by id (no owner check: callers decide who may see it). */
    public Optional<TrackView> find(TrackId id) {
        return uploads.find(id).map(TrackView::of);
    }

    /**
     * A short-lived read URL of the cover of {@code upload} (from {@link #mine} or {@link #find}; no row is read).
     *
     * @throws com.jeeklee.loft.shared.exception.AbstractException {@code UPL-008} the store cannot sign a URL. Callers
     *     answering a request that already changed something (or listing many uploads) should treat that as "no URL"
     *     for this item rather than fail the whole response.
     */
    public Optional<URI> coverUrl(TrackView upload) {
        String key = upload.coverKey();
        return key == null ? Optional.empty() : Optional.of(read(key).uri());
    }

    /**
     * What a player needs (no owner or audience check: playback checks the audience first, ruling R9).
     *
     * @throws com.jeeklee.loft.shared.exception.AbstractException {@code UPL-008} the store cannot sign a URL
     */
    public Optional<TrackMedia> media(TrackId id) {
        return uploads.find(id).map(upload -> {
            TrackReadUrl audio = read(upload.audioKey());
            Optional<TrackReadUrl> cover = upload.coverKey().map(this::read);
            Instant expiresAt = cover.map(TrackReadUrl::expiresAt)
                    .filter(at -> at.isBefore(audio.expiresAt()))
                    .orElse(audio.expiresAt());
            return new TrackMedia(
                    audio.uri(),
                    cover.map(TrackReadUrl::uri),
                    expiresAt,
                    upload.audio().encoderDelaySamples(),
                    upload.audio().encoderPaddingSamples());
        });
    }

    private TrackReadUrl read(String key) {
        try {
            return objects.readUrl(key, MEDIA_URL_TTL);
        } catch (TrackFileException e) {
            throw ExceptionCreator.create(TrackErrorCode.STORAGE_UNAVAILABLE, e);
        }
    }
}
