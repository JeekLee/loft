package com.jeeklee.loft.track.infrastructure.external.mp3;

import com.jeeklee.loft.track.application.port.Mp3Probe;
import com.jeeklee.loft.track.application.port.ProbedMp3;
import com.jeeklee.loft.track.domain.model.track.AudioFacts;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;
import lombok.extern.slf4j.Slf4j;
import org.jaudiotagger.tag.FieldKey;
import org.jaudiotagger.tag.id3.AbstractID3v2Tag;
import org.jaudiotagger.tag.id3.ID3v22Tag;
import org.jaudiotagger.tag.id3.ID3v23Tag;
import org.jaudiotagger.tag.id3.ID3v24Tag;
import org.jaudiotagger.tag.images.Artwork;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * {@link Mp3Probe} over a staged file (at most 20 MB, memory-mapped, never loaded onto the heap): frames and length
 * from {@link MpegFrameScanner}, tags from jaudiotagger's ID3v2.2/2.3/2.4 readers. A tag that cannot be read is
 * ignored (the audio is what decides whether the file is an mp3).
 */
// Preserve the production logger category across the BC package rename (ADR-0039).
@Slf4j(topic = "com.jeeklee.loft.library.infrastructure.external.mp3.FileMp3Probe")
@Component
class FileMp3Probe implements Mp3Probe {

    /** jaudiotagger logs every oddity of a tag through java.util.logging; held so the level sticks. */
    private static final Logger JAUDIOTAGGER = Logger.getLogger("org.jaudiotagger");

    static {
        JAUDIOTAGGER.setLevel(Level.OFF);
    }

    @Override
    public ProbedMp3 probe(Path file) {
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ)) {
            MappedByteBuffer buffer = channel.map(FileChannel.MapMode.READ_ONLY, 0, channel.size());
            AudioFacts audio = MpegFrameScanner.scan(buffer);
            AbstractID3v2Tag tag = readTag(buffer);
            if (tag == null) {
                return new ProbedMp3(audio, Optional.empty(), Optional.empty(), Optional.empty());
            }
            return new ProbedMp3(audio, text(tag, FieldKey.TITLE), text(tag, FieldKey.ARTIST), picture(tag));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static @Nullable AbstractID3v2Tag readTag(ByteBuffer buffer) {
        if (buffer.limit() < 10 || buffer.get(0) != 'I' || buffer.get(1) != 'D' || buffer.get(2) != '3') {
            return null;
        }
        ByteBuffer tagBytes = buffer.duplicate();
        tagBytes.position(0);
        tagBytes.limit(Math.min(buffer.limit(), MpegFrameScanner.audioStart(buffer)));
        ByteBuffer slice = tagBytes.slice();
        try {
            return switch (buffer.get(3)) {
                case 2 -> new ID3v22Tag(slice, "upload");
                case 3 -> new ID3v23Tag(slice, "upload");
                case 4 -> new ID3v24Tag(slice, "upload");
                default -> null;
            };
        } catch (Exception | StackOverflowError e) {
            log.debug("Ignoring an unreadable ID3 tag: {}", e.toString());
            return null;
        }
    }

    private static Optional<String> text(AbstractID3v2Tag tag, FieldKey key) {
        try {
            String value = tag.getFirst(key);
            return value == null || value.isBlank() ? Optional.empty() : Optional.of(value.strip());
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    private static Optional<byte[]> picture(AbstractID3v2Tag tag) {
        try {
            Artwork artwork = tag.getFirstArtwork();
            byte[] data = artwork == null ? null : artwork.getBinaryData();
            return data == null || data.length == 0 ? Optional.empty() : Optional.of(data);
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }
}
