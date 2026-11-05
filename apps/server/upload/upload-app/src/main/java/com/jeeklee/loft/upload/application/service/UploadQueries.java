package com.jeeklee.loft.upload.application.service;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.upload.application.port.ObjectStore;
import com.jeeklee.loft.upload.application.port.ObjectStoreException;
import com.jeeklee.loft.upload.application.port.ReadUrl;
import com.jeeklee.loft.upload.application.repository.UploadRepository;
import com.jeeklee.loft.upload.domain.exception.UploadErrorCode;
import com.jeeklee.loft.upload.domain.model.MemberId;
import com.jeeklee.loft.upload.domain.model.Upload;
import com.jeeklee.loft.upload.domain.model.UploadId;
import com.jeeklee.loft.upload.domain.model.UploadLimits;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** Reads of the upload library: my uploads, one upload, its media URLs and its lyrics. */
@Service
public class UploadQueries {

    /** How long a media read URL lives (ruling R8: 1 hour). */
    public static final Duration MEDIA_URL_TTL = Duration.ofHours(1);

    private final UploadRepository uploads;
    private final ObjectStore objects;

    public UploadQueries(UploadRepository uploads, ObjectStore objects) {
        this.uploads = uploads;
        this.objects = objects;
    }

    /** {@code owner}'s uploads, newest first, and their storage use. */
    public MyUploads mine(MemberId owner) {
        return new MyUploads(
                uploads.byOwner(owner).stream().map(UploadView::of).toList(),
                uploads.usedBytes(owner),
                UploadLimits.QUOTA_BYTES);
    }

    /** Any upload by id (no owner check: callers decide who may see it). */
    public Optional<UploadView> find(UploadId id) {
        return uploads.find(id).map(UploadView::of);
    }

    /**
     * A short-lived read URL of the cover of {@code upload} (from {@link #mine} or {@link #find}; no row is read).
     *
     * @throws com.jeeklee.loft.shared.exception.AbstractException {@code UPL-008} the store cannot sign a URL. Callers
     *     answering a request that already changed something (or listing many uploads) should treat that as "no URL"
     *     for this item rather than fail the whole response.
     */
    public Optional<URI> coverUrl(UploadView upload) {
        String key = upload.coverKey();
        return key == null ? Optional.empty() : Optional.of(read(key).uri());
    }

    /**
     * What a player needs (no owner or audience check: playback checks the audience first, ruling R9).
     *
     * @throws com.jeeklee.loft.shared.exception.AbstractException {@code UPL-008} the store cannot sign a URL
     */
    public Optional<UploadMedia> media(UploadId id) {
        return uploads.find(id).map(upload -> {
            ReadUrl audio = read(upload.audioKey());
            Optional<ReadUrl> cover = upload.coverKey().map(this::read);
            Instant expiresAt = cover.map(ReadUrl::expiresAt)
                    .filter(at -> at.isBefore(audio.expiresAt()))
                    .orElse(audio.expiresAt());
            return new UploadMedia(
                    audio.uri(),
                    cover.map(ReadUrl::uri),
                    upload.lyrics().text(),
                    upload.lyrics().kind(),
                    expiresAt,
                    upload.audio().encoderDelaySamples(),
                    upload.audio().encoderPaddingSamples());
        });
    }

    /**
     * The lyrics of {@code owner}'s upload.
     *
     * @throws com.jeeklee.loft.shared.exception.AbstractException {@code UPL-004} no such upload of {@code owner}
     */
    public UploadLyrics lyrics(MemberId owner, UploadId id) {
        Upload upload = uploads.find(id)
                .filter(u -> u.ownedBy(owner))
                .orElseThrow(() -> ExceptionCreator.create(UploadErrorCode.UPLOAD_NOT_FOUND));
        return new UploadLyrics(upload.lyrics().text(), upload.lyrics().kind());
    }

    private ReadUrl read(String key) {
        try {
            return objects.readUrl(key, MEDIA_URL_TTL);
        } catch (ObjectStoreException e) {
            throw ExceptionCreator.create(UploadErrorCode.STORAGE_UNAVAILABLE, e);
        }
    }
}
