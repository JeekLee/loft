package com.jeeklee.loft.library.application.testing;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Tiny mp3 files built in code (no binaries in the repo): MPEG-1 Layer III, 44.1 kHz, joint stereo frames with
 * silent (zero) payloads, which is all a header-level reader needs. A frame holds 1152 samples (about 26.12 ms).
 */
public final class Mp3Fixtures {

    public static final int SAMPLE_RATE = 44_100;
    public static final int SAMPLES_PER_FRAME = 1152;

    /** 128 kbps: 144 * 128000 / 44100 = 417 bytes per frame (no padding). */
    public static final int FRAME_128 = 417;

    /** 320 kbps: 144 * 320000 / 44100 = 1044 bytes per frame. */
    public static final int FRAME_320 = 1044;

    private static final int BITRATE_INDEX_128 = 9;
    private static final int BITRATE_INDEX_320 = 14;

    private Mp3Fixtures() {}

    /** {@code frames} frames at 128 kbps, no Xing tag (the length comes from counting frames). */
    public static byte[] cbr(int frames) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(frames * FRAME_128);
        for (int i = 0; i < frames; i++) {
            out.writeBytes(frame(BITRATE_INDEX_128, FRAME_128));
        }
        return out.toByteArray();
    }

    /** As many 128 kbps frames as fit into exactly {@code bytes} bytes; the rest is zero filler after the frames. */
    public static byte[] cbrOfSize(long bytes) {
        int frames = (int) (bytes / FRAME_128);
        byte[] audio = cbr(frames);
        return Arrays.copyOf(audio, Math.toIntExact(bytes));
    }

    /**
     * A VBR file: a Xing frame (frame count, byte count, TOC, quality) with a LAME tag holding the encoder delay and
     * padding, then {@code frames} audio frames alternating 128 and 320 kbps.
     */
    public static byte[] vbr(int frames, int encoderDelay, int encoderPadding) {
        ByteArrayOutputStream audio = new ByteArrayOutputStream();
        for (int i = 0; i < frames; i++) {
            audio.writeBytes(i % 2 == 0 ? frame(BITRATE_INDEX_128, FRAME_128) : frame(BITRATE_INDEX_320, FRAME_320));
        }
        byte[] xing = frame(BITRATE_INDEX_128, FRAME_128);
        int at = 4 + 32; // header + MPEG-1 stereo side information
        at = put(xing, at, "Xing".getBytes(StandardCharsets.US_ASCII));
        at = putInt(xing, at, 0x0F); // frames, bytes, TOC, quality
        at = putInt(xing, at, frames);
        at = putInt(xing, at, FRAME_128 + audio.size());
        at += 100; // TOC (zeros are fine for a reader that only wants the length)
        at = putInt(xing, at, 50); // quality
        int lame = at;
        put(xing, lame, "LAME3.100".getBytes(StandardCharsets.US_ASCII));
        int delayPadding = lame + 21;
        xing[delayPadding] = (byte) (encoderDelay >> 4);
        xing[delayPadding + 1] = (byte) (((encoderDelay & 0x0F) << 4) | (encoderPadding >> 8));
        xing[delayPadding + 2] = (byte) encoderPadding;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(xing);
        out.writeBytes(audio.toByteArray());
        return out.toByteArray();
    }

    /** Length in milliseconds of {@code frames} frames. */
    public static long durationMs(int frames) {
        return (long) frames * SAMPLES_PER_FRAME * 1000 / SAMPLE_RATE;
    }

    /** {@code tag} followed by {@code audio}. */
    public static byte[] concat(byte[] tag, byte[] audio) {
        byte[] out = Arrays.copyOf(tag, tag.length + audio.length);
        System.arraycopy(audio, 0, out, tag.length, audio.length);
        return out;
    }

    /** An ID3v2.4 tag builder (UTF-8 text frames, one APIC). */
    public static Id3 id3() {
        return new Id3();
    }

    /** A PNG of {@code size} bytes: the signature then filler (enough for format sniffing). */
    public static byte[] png(int size) {
        byte[] bytes = new byte[size];
        byte[] signature = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
        System.arraycopy(signature, 0, bytes, 0, Math.min(size, signature.length));
        return bytes;
    }

    /** A JPEG of {@code size} bytes: SOI + APP0 marker then filler. */
    public static byte[] jpeg(int size) {
        byte[] bytes = new byte[size];
        byte[] signature = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0};
        System.arraycopy(signature, 0, bytes, 0, Math.min(size, signature.length));
        return bytes;
    }

    private static byte[] frame(int bitrateIndex, int length) {
        byte[] frame = new byte[length];
        frame[0] = (byte) 0xFF;
        frame[1] = (byte) 0xFB; // MPEG-1, Layer III, no CRC
        frame[2] = (byte) (bitrateIndex << 4); // 44.1 kHz, no padding
        frame[3] = (byte) 0x40; // joint stereo
        return frame;
    }

    private static int put(byte[] target, int at, byte[] bytes) {
        System.arraycopy(bytes, 0, target, at, bytes.length);
        return at + bytes.length;
    }

    private static int putInt(byte[] target, int at, int value) {
        target[at] = (byte) (value >>> 24);
        target[at + 1] = (byte) (value >>> 16);
        target[at + 2] = (byte) (value >>> 8);
        target[at + 3] = (byte) value;
        return at + 4;
    }

    /** Builds an ID3v2.4 tag. */
    public static final class Id3 {

        private final ByteArrayOutputStream frames = new ByteArrayOutputStream();

        private Id3() {}

        public Id3 title(String title) {
            return text("TIT2", title);
        }

        public Id3 artist(String artist) {
            return text("TPE1", artist);
        }

        /** An APIC frame (front cover) with {@code mime} and {@code data}. */
        public Id3 picture(String mime, byte[] data) {
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            body.write(0); // ISO-8859-1 description
            body.writeBytes(mime.getBytes(StandardCharsets.ISO_8859_1));
            body.write(0);
            body.write(3); // front cover
            body.write(0); // empty description
            body.writeBytes(data);
            return frame("APIC", body.toByteArray());
        }

        public byte[] build() {
            byte[] body = frames.toByteArray();
            ByteArrayOutputStream tag = new ByteArrayOutputStream();
            tag.writeBytes("ID3".getBytes(StandardCharsets.US_ASCII));
            tag.write(4);
            tag.write(0);
            tag.write(0);
            tag.writeBytes(syncsafe(body.length));
            tag.writeBytes(body);
            return tag.toByteArray();
        }

        private Id3 text(String id, String value) {
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            body.write(3); // UTF-8
            body.writeBytes(value.getBytes(StandardCharsets.UTF_8));
            return frame(id, body.toByteArray());
        }

        private Id3 frame(String id, byte[] body) {
            frames.writeBytes(id.getBytes(StandardCharsets.US_ASCII));
            frames.writeBytes(syncsafe(body.length));
            frames.write(0);
            frames.write(0);
            frames.writeBytes(body);
            return this;
        }

        private static byte[] syncsafe(int value) {
            return new byte[] {
                (byte) ((value >> 21) & 0x7F),
                (byte) ((value >> 14) & 0x7F),
                (byte) ((value >> 7) & 0x7F),
                (byte) (value & 0x7F)
            };
        }
    }
}
