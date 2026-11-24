package com.jeeklee.loft.library.infrastructure.external.mp3;

import com.jeeklee.loft.library.domain.exception.TrackErrorCode;
import com.jeeklee.loft.library.domain.model.track.AudioFacts;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import org.jspecify.annotations.Nullable;

/**
 * Reads MPEG audio Layer III frame headers (MPEG-1, 2 and 2.5): finds the first frame after the ID3v2 tag(s), takes
 * the length from a Xing/Info or VBRI header when there is one and otherwise counts every frame, and reads the
 * encoder delay and padding from a LAME tag.
 *
 * <p>Counting resyncs past corrupt stretches and embedded ID3 tags, so such a file is not cut short.
 *
 * <p>A Xing/VBRI frame count is used only when the bytes that follow could hold that many frames; otherwise (a
 * truncated or crafted file) the frames are counted.
 *
 * <p>A file counts as an mp3 only when two consecutive valid headers with the same version and sample rate are found
 * within the first {@value #SYNC_SEARCH} bytes after the tags (or a single frame ends exactly at the end of the file),
 * which a PNG or random bytes practically never have.
 */
final class MpegFrameScanner {

    /** How far after the ID3 tag the first frame may start (encoders sometimes pad). */
    static final int SYNC_SEARCH = 64 * 1024;

    private static final int[] BITRATES_V1 = {0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320};
    private static final int[] BITRATES_V2 = {0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160};
    private static final int[][] SAMPLE_RATES = {
        {11_025, 12_000, 8_000}, // MPEG-2.5 (version bits 00)
        {}, // reserved
        {22_050, 24_000, 16_000}, // MPEG-2
        {44_100, 48_000, 32_000} // MPEG-1
    };

    private MpegFrameScanner() {}

    /** Where the audio starts: after every ID3v2 tag at the start of {@code buffer}. */
    static int audioStart(ByteBuffer buffer) {
        int position = 0;
        while (position + 10 <= buffer.limit()
                && buffer.get(position) == 'I'
                && buffer.get(position + 1) == 'D'
                && buffer.get(position + 2) == '3') {
            int size = syncsafe(buffer, position + 6);
            boolean footer = (buffer.get(position + 5) & 0x10) != 0;
            long next = (long) position + 10 + size + (footer ? 10 : 0);
            if (size < 0 || next > buffer.limit()) {
                return buffer.limit();
            }
            position = (int) next;
        }
        return position;
    }

    /**
     * @throws com.jeeklee.loft.shared.exception.BadRequestException {@code UPL-001} no Layer III frames
     */
    static AudioFacts scan(ByteBuffer buffer) {
        int start = audioStart(buffer);
        int first = findFirstFrame(buffer, start);
        if (first < 0) {
            throw ExceptionCreator.create(TrackErrorCode.NOT_MP3);
        }
        Header header = Header.at(buffer, first);
        if (header == null) {
            throw ExceptionCreator.create(TrackErrorCode.NOT_MP3);
        }
        VbrInfo vbr = vbrInfo(buffer, first, header);
        long samples;
        if (vbr != null && vbr.frames() > 0 && vbr.frames() <= maxFrames(buffer, first + header.length(), header)) {
            samples = (long) vbr.frames() * header.samplesPerFrame();
        } else {
            samples = countSamples(buffer, vbr == null ? first : first + header.length());
        }
        long durationMs = samples * 1000 / header.sampleRate();
        if (durationMs < 1) {
            throw ExceptionCreator.create(TrackErrorCode.NOT_MP3);
        }
        Integer delay = vbr == null ? null : vbr.encoderDelay();
        Integer padding = vbr == null ? null : vbr.encoderPadding();
        return new AudioFacts(durationMs, delay, padding);
    }

    private static int findFirstFrame(ByteBuffer buffer, int start) {
        int end = (int) Math.min(buffer.limit() - 4L, (long) start + SYNC_SEARCH);
        for (int position = start; position <= end; position++) {
            Header header = Header.at(buffer, position);
            if (header == null) {
                continue;
            }
            int next = position + header.length();
            if (next == buffer.limit()) {
                return position;
            }
            Header following = Header.at(buffer, next);
            if (following != null && following.sameStreamAs(header)) {
                return position;
            }
        }
        return -1;
    }

    /**
     * The most frames the bytes after {@code position} could hold at the stream's lowest bitrate: a Xing/VBRI count
     * above it comes from a truncated or crafted file and is not trusted.
     */
    private static long maxFrames(ByteBuffer buffer, int position, Header header) {
        long bytes = Math.max(0, buffer.limit() - position);
        return bytes / header.minimumLength() + 1;
    }

    /**
     * Sums the samples of every frame from {@code position}. Where no valid header follows a frame (a corrupt stretch
     * or an embedded ID3 tag), it resyncs: skips the tag, or scans up to {@value #SYNC_SEARCH} bytes ahead for the
     * next pair of consistent headers. It stops at the end, at a cut-off last frame, or when no resync point is found.
     */
    private static long countSamples(ByteBuffer buffer, int position) {
        long samples = 0;
        Header first = null;
        while (position + 4 <= buffer.limit()) {
            Header header = Header.at(buffer, position);
            if (header == null || (first != null && !header.sameStreamAs(first))) {
                int next = first == null ? -1 : resync(buffer, position, first);
                if (next < 0) {
                    break;
                }
                position = next;
                continue;
            }
            if (first == null) {
                first = header;
            }
            if (position + header.length() > buffer.limit()) {
                break; // a cut-off last frame does not play
            }
            samples += header.samplesPerFrame();
            position += header.length();
        }
        return samples;
    }

    /** Where counting continues after a bad position: past an ID3v2 tag, or the next consistent header pair. */
    private static int resync(ByteBuffer buffer, int position, Header stream) {
        int afterTag = skipTag(buffer, position);
        if (afterTag > position) {
            return afterTag;
        }
        int end = (int) Math.min(buffer.limit() - 4L, (long) position + SYNC_SEARCH);
        for (int candidate = position + 1; candidate <= end; candidate++) {
            Header header = Header.at(buffer, candidate);
            if (header == null || !header.sameStreamAs(stream)) {
                continue;
            }
            int next = candidate + header.length();
            if (next == buffer.limit()) {
                return candidate;
            }
            Header following = Header.at(buffer, next);
            if (following != null && following.sameStreamAs(stream)) {
                return candidate;
            }
        }
        return -1;
    }

    /** The position after an ID3v2 tag starting at {@code position}, or {@code position} when there is none. */
    private static int skipTag(ByteBuffer buffer, int position) {
        if (position + 10 > buffer.limit()
                || buffer.get(position) != 'I'
                || buffer.get(position + 1) != 'D'
                || buffer.get(position + 2) != '3') {
            return position;
        }
        int size = syncsafe(buffer, position + 6);
        boolean footer = (buffer.get(position + 5) & 0x10) != 0;
        long next = (long) position + 10 + size + (footer ? 10 : 0);
        return size < 0 || next > buffer.limit() ? position : (int) next;
    }

    /** A Xing/Info (optionally with a LAME tag) or VBRI header inside the first frame, or null. */
    private static @Nullable VbrInfo vbrInfo(ByteBuffer buffer, int frame, Header header) {
        int xing = frame + 4 + header.sideInfoLength();
        if (matches(buffer, xing, "Xing") || matches(buffer, xing, "Info")) {
            int flags = intAt(buffer, xing + 4);
            int at = xing + 8;
            int frames = 0;
            if ((flags & 0x1) != 0) {
                frames = intAt(buffer, at);
                at += 4;
            }
            if ((flags & 0x2) != 0) {
                at += 4;
            }
            if ((flags & 0x4) != 0) {
                at += 100;
            }
            if ((flags & 0x8) != 0) {
                at += 4;
            }
            Integer delay = null;
            Integer padding = null;
            if (isLameTag(buffer, at) && at + 24 <= buffer.limit()) {
                int b0 = buffer.get(at + 21) & 0xFF;
                int b1 = buffer.get(at + 22) & 0xFF;
                int b2 = buffer.get(at + 23) & 0xFF;
                delay = (b0 << 4) | (b1 >> 4);
                padding = ((b1 & 0x0F) << 8) | b2;
            }
            return new VbrInfo(Math.max(frames, 0), delay, padding);
        }
        int vbri = frame + 4 + 32;
        if (matches(buffer, vbri, "VBRI") && vbri + 18 <= buffer.limit()) {
            return new VbrInfo(Math.max(intAt(buffer, vbri + 14), 0), null, null);
        }
        return null;
    }

    private static boolean isLameTag(ByteBuffer buffer, int at) {
        return matches(buffer, at, "LAME") || matches(buffer, at, "Lavc") || matches(buffer, at, "Lavf");
    }

    private static boolean matches(ByteBuffer buffer, int at, String ascii) {
        byte[] expected = ascii.getBytes(StandardCharsets.US_ASCII);
        if (at < 0 || at + expected.length > buffer.limit()) {
            return false;
        }
        for (int i = 0; i < expected.length; i++) {
            if (buffer.get(at + i) != expected[i]) {
                return false;
            }
        }
        return true;
    }

    private static int intAt(ByteBuffer buffer, int at) {
        if (at + 4 > buffer.limit()) {
            return 0;
        }
        return ((buffer.get(at) & 0xFF) << 24)
                | ((buffer.get(at + 1) & 0xFF) << 16)
                | ((buffer.get(at + 2) & 0xFF) << 8)
                | (buffer.get(at + 3) & 0xFF);
    }

    private static int syncsafe(ByteBuffer buffer, int at) {
        int value = 0;
        for (int i = 0; i < 4; i++) {
            int b = buffer.get(at + i) & 0xFF;
            if ((b & 0x80) != 0) {
                return -1;
            }
            value = (value << 7) | b;
        }
        return value;
    }

    private record VbrInfo(
            int frames,
            @Nullable Integer encoderDelay,
            @Nullable Integer encoderPadding) {}

    /** One parsed Layer III frame header. */
    private record Header(int version, int sampleRate, int length, int samplesPerFrame, int sideInfoLength) {

        static @Nullable Header at(ByteBuffer buffer, int position) {
            if (position < 0 || position + 4 > buffer.limit()) {
                return null;
            }
            int b0 = buffer.get(position) & 0xFF;
            int b1 = buffer.get(position + 1) & 0xFF;
            int b2 = buffer.get(position + 2) & 0xFF;
            int b3 = buffer.get(position + 3) & 0xFF;
            if (b0 != 0xFF || (b1 & 0xE0) != 0xE0) {
                return null;
            }
            int version = (b1 >> 3) & 0x3;
            int layer = (b1 >> 1) & 0x3;
            int bitrateIndex = b2 >> 4;
            int sampleRateIndex = (b2 >> 2) & 0x3;
            if (version == 1 || layer != 1 || bitrateIndex == 0 || bitrateIndex == 15 || sampleRateIndex == 3) {
                return null; // reserved version, not Layer III, free-format or bad bitrate, reserved sample rate
            }
            if ((b3 & 0x3) == 2) {
                return null; // reserved emphasis
            }
            boolean mpeg1 = version == 3;
            int bitrate = (mpeg1 ? BITRATES_V1 : BITRATES_V2)[bitrateIndex] * 1000;
            int sampleRate = SAMPLE_RATES[version][sampleRateIndex];
            int padding = (b2 >> 1) & 0x1;
            int length = (mpeg1 ? 144 : 72) * bitrate / sampleRate + padding;
            boolean mono = (b3 >> 6) == 3;
            int sideInfo = mpeg1 ? (mono ? 17 : 32) : (mono ? 9 : 17);
            return new Header(version, sampleRate, length, mpeg1 ? 1152 : 576, sideInfo);
        }

        /** The shortest frame of this version and sample rate (lowest bitrate, no padding). */
        int minimumLength() {
            boolean mpeg1 = version == 3;
            int bitrate = (mpeg1 ? BITRATES_V1 : BITRATES_V2)[1] * 1000;
            return (mpeg1 ? 144 : 72) * bitrate / sampleRate;
        }

        boolean sameStreamAs(Header other) {
            return version == other.version && sampleRate == other.sampleRate;
        }
    }
}
