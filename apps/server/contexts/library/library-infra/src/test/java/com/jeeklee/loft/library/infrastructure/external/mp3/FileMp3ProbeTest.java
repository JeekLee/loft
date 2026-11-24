package com.jeeklee.loft.library.infrastructure.external.mp3;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.jeeklee.loft.library.application.port.ProbedMp3;
import com.jeeklee.loft.library.application.testing.Mp3Fixtures;
import com.jeeklee.loft.shared.exception.AbstractException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FileMp3ProbeTest {

    @TempDir
    Path dir;

    private final FileMp3Probe probe = new FileMp3Probe();

    @Test
    void cbrLengthComesFromCountingFrames() throws IOException {
        ProbedMp3 probed = probe.probe(file(Mp3Fixtures.cbr(1_000)));

        assertThat(probed.audio().durationMs()).isCloseTo(Mp3Fixtures.durationMs(1_000), within(1L));
        assertThat(probed.audio().encoderDelaySamples()).isNull();
        assertThat(probed.audio().encoderPaddingSamples()).isNull();
        assertThat(probed.title()).isEmpty();
        assertThat(probed.artist()).isEmpty();
        assertThat(probed.picture()).isEmpty();
    }

    @Test
    void vbrLengthComesFromTheXingTagWithinFiftyMilliseconds() throws IOException {
        // 2,300 frames is about 60 s; the frames themselves alternate 128/320 kbps, so a byte-rate guess would be off.
        ProbedMp3 probed = probe.probe(file(Mp3Fixtures.vbr(2_300, 576, 1_234)));

        assertThat(probed.audio().durationMs()).isCloseTo(Mp3Fixtures.durationMs(2_300), within(50L));
        assertThat(probed.audio().encoderDelaySamples()).isEqualTo(576);
        assertThat(probed.audio().encoderPaddingSamples()).isEqualTo(1_234);
    }

    @Test
    void aXingCountTheBytesCannotHoldIsIgnored() throws IOException {
        // A truncated (or crafted) VBR file whose Xing tag says 2,300 frames (~60 s) while only 10 frames follow:
        // even at the lowest bitrate those bytes hold far fewer frames, so the probe counts the frames that are there
        // instead of claiming a minute of silence.
        byte[] vbr = Mp3Fixtures.vbr(2_300, 576, 1_234);
        byte[] truncated = java.util.Arrays.copyOf(vbr, Mp3Fixtures.FRAME_128 * 6 + Mp3Fixtures.FRAME_320 * 5);

        ProbedMp3 probed = probe.probe(file(truncated));

        assertThat(probed.audio().durationMs()).isCloseTo(Mp3Fixtures.durationMs(10), within(1L));
        assertThat(probed.audio().encoderDelaySamples()).isEqualTo(576);
    }

    @Test
    void id3TitleArtistAndPictureAreRead() throws IOException {
        byte[] cover = Mp3Fixtures.png(2_000);
        byte[] tag = Mp3Fixtures.id3()
                .title("밤편지")
                .artist("아이유")
                .picture("image/png", cover)
                .build();

        ProbedMp3 probed = probe.probe(file(Mp3Fixtures.concat(tag, Mp3Fixtures.cbr(100))));

        assertThat(probed.title()).contains("밤편지");
        assertThat(probed.artist()).contains("아이유");
        assertThat(probed.picture())
                .hasValueSatisfying(bytes -> assertThat(bytes).isEqualTo(cover));
        assertThat(probed.audio().durationMs()).isCloseTo(Mp3Fixtures.durationMs(100), within(1L));
    }

    @Test
    void trailingFillerAfterTheFramesIsFine() throws IOException {
        ProbedMp3 probed = probe.probe(file(Mp3Fixtures.cbrOfSize(20L * 1024 * 1024)));

        int frames = (int) (20L * 1024 * 1024 / Mp3Fixtures.FRAME_128);
        assertThat(probed.audio().durationMs()).isCloseTo(Mp3Fixtures.durationMs(frames), within(1L));
    }

    @Test
    void aJunkRunMidStreamIsSkipped() throws IOException {
        // Review M8: 300 frames, 5,000 bytes of junk (a corrupt stretch), 300 more frames and an embedded ID3 tag with
        // a 100 KB picture before the last 100. Counting must resync past both and find all 700 frames.
        byte[] junk = new byte[5_000];
        java.util.Arrays.fill(junk, (byte) 0x55);
        byte[] tag =
                Mp3Fixtures.id3().picture("image/png", Mp3Fixtures.png(100_000)).build();
        byte[] audio = Mp3Fixtures.concat(
                Mp3Fixtures.concat(Mp3Fixtures.concat(Mp3Fixtures.cbr(300), junk), Mp3Fixtures.cbr(300)),
                Mp3Fixtures.concat(tag, Mp3Fixtures.cbr(100)));

        ProbedMp3 probed = probe.probe(file(audio));

        assertThat(probed.audio().durationMs()).isCloseTo(Mp3Fixtures.durationMs(700), within(1L));
    }

    @Test
    void trailingJunkWithoutMoreFramesEndsTheCount() throws IOException {
        byte[] noise = new byte[100_000];
        new Random(7).nextBytes(noise);

        ProbedMp3 probed = probe.probe(file(Mp3Fixtures.concat(Mp3Fixtures.cbr(50), noise)));

        assertThat(probed.audio().durationMs()).isCloseTo(Mp3Fixtures.durationMs(50), within(30L));
    }

    @Test
    void aPngNamedMp3IsNotAnMp3() throws IOException {
        assertNotMp3(Mp3Fixtures.png(50_000));
    }

    @Test
    void randomBytesEmptyFilesAndTagsWithoutAudioAreNotMp3s() throws IOException {
        byte[] noise = new byte[200_000];
        new Random(42).nextBytes(noise);
        assertNotMp3(noise);
        assertNotMp3(new byte[0]);
        assertNotMp3(Mp3Fixtures.id3().title("only a tag").build());
        // A lone frame sync followed by garbage is not enough: the next header must follow the first frame.
        byte[] lonely = new byte[5_000];
        lonely[0] = (byte) 0xFF;
        lonely[1] = (byte) 0xFB;
        lonely[2] = (byte) 0x90;
        lonely[3] = (byte) 0x40;
        lonely[Mp3Fixtures.FRAME_128] = 0x12;
        assertNotMp3(lonely);
    }

    @Test
    void aBrokenTagStillLeavesAValidMp3() throws IOException {
        // An ID3 header whose frames are garbage: the tag is ignored, the audio is what counts.
        byte[] tag = Mp3Fixtures.id3().title("x").build();
        tag[10] = 'z';
        tag[11] = 'z';
        ProbedMp3 probed = probe.probe(file(Mp3Fixtures.concat(tag, Mp3Fixtures.cbr(10))));

        assertThat(probed.audio().durationMs()).isCloseTo(Mp3Fixtures.durationMs(10), within(1L));
        assertThat(probed.title()).isEmpty();
    }

    private void assertNotMp3(byte[] bytes) throws IOException {
        Path file = file(bytes);
        assertThatThrownBy(() -> probe.probe(file))
                .isInstanceOf(AbstractException.class)
                .extracting(e -> ((AbstractException) e).errorCode().getCode())
                .isEqualTo("UPL-001");
    }

    private Path file(byte[] bytes) throws IOException {
        Path file = Files.createTempFile(dir, "probe-", ".mp3");
        Files.write(file, bytes);
        return file;
    }
}
