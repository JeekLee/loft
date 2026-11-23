package com.jeeklee.loft.library.application.testing;

import com.jeeklee.loft.library.application.port.Mp3Probe;
import com.jeeklee.loft.library.application.port.ProbedMp3;
import com.jeeklee.loft.library.domain.exception.TrackErrorCode;
import com.jeeklee.loft.library.domain.model.track.AudioFacts;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * Accepts any file starting with an MPEG frame sync ({@code FF Ex}) and reports the tags it was told to (the real
 * frame and ID3 reading is tested in upload-infra).
 */
public final class StubMp3Probe implements Mp3Probe {

    private AudioFacts audio = new AudioFacts(180_000, 576, 1_000);
    private @Nullable String title;
    private @Nullable String artist;
    private byte @Nullable [] picture;

    @Override
    public ProbedMp3 probe(Path file) {
        try (InputStream in = Files.newInputStream(file)) {
            int first = in.read();
            int second = in.read();
            if (first != 0xFF || (second & 0xE0) != 0xE0) {
                throw ExceptionCreator.create(TrackErrorCode.NOT_MP3);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return new ProbedMp3(
                audio, Optional.ofNullable(title), Optional.ofNullable(artist), Optional.ofNullable(picture));
    }

    public StubMp3Probe tags(@Nullable String title, @Nullable String artist) {
        this.title = title;
        this.artist = artist;
        return this;
    }

    public StubMp3Probe picture(byte @Nullable [] picture) {
        this.picture = picture;
        return this;
    }

    public StubMp3Probe audio(AudioFacts audio) {
        this.audio = audio;
        return this;
    }
}
