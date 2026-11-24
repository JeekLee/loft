package com.jeeklee.loft.library.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.library.domain.model.common.MemberId;
import com.jeeklee.loft.library.domain.model.track.AudioFacts;
import com.jeeklee.loft.library.domain.model.track.Cover;
import com.jeeklee.loft.library.domain.model.track.CoverFormat;
import com.jeeklee.loft.library.domain.model.track.StorageQuota;
import com.jeeklee.loft.library.domain.model.track.TrackId;
import com.jeeklee.loft.library.domain.model.track.TrackTitle;
import com.jeeklee.loft.library.domain.model.track.UploadTrack;
import com.jeeklee.loft.shared.exception.AbstractException;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class TrackValuesTest {

    private static final long MIB = 1024L * 1024L;
    private static final String TOKEN = "0123456789abcdef";

    @Test
    void titleIsOneToHundredCodePointsAfterTrimming() {
        assertCode(() -> TrackTitle.of(""), "UPL-006");
        assertCode(() -> TrackTitle.of("   "), "UPL-006");
        assertThat(TrackTitle.of(" a ").value()).isEqualTo("a");
        assertThat(TrackTitle.of("가".repeat(100)).value()).hasSize(100);
        assertCode(() -> TrackTitle.of("가".repeat(101)), "UPL-006");
        // 100 code points outside the BMP (200 UTF-16 units) are still 100 characters.
        String emoji = "🎵";
        assertThat(TrackTitle.of(emoji.repeat(100)).value()).isEqualTo(emoji.repeat(100));
        assertCode(() -> TrackTitle.of(emoji.repeat(101)), "UPL-006");
    }

    @Test
    void derivedTitlesAreCutInsteadOfRefused() {
        assertThat(TrackTitle.derived("x".repeat(150)).value()).isEqualTo("x".repeat(100));
        assertThat(TrackTitle.derived("  ").value()).isEqualTo("Untitled");
        String emoji = "🎵";
        assertThat(TrackTitle.derived(emoji.repeat(101)).value()).isEqualTo(emoji.repeat(100));
    }

    @Test
    void aCoverTokenIsSixteenHexDigits() {
        assertThatThrownBy(() -> new Cover(CoverFormat.PNG, 10, "short")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Cover(CoverFormat.PNG, 10, "0123456789ABCDEF"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void objectKeysNameTheirUpload() {
        TrackId id = new TrackId("0190a000-0000-7000-8000-000000000001");
        MemberId owner = new MemberId("0190a000-0000-7000-8000-0000000000aa");

        assertThat(UploadTrack.trackOf("uploads/" + owner + "/" + id + ".mp3")).contains(id);
        assertThat(UploadTrack.trackOf("covers/" + id + "-" + TOKEN + ".png")).contains(id);
        assertThat(UploadTrack.trackOf("covers/" + id + ".png")).isEmpty();
        assertThat(UploadTrack.trackOf("elsewhere/" + id + ".mp3")).isEmpty();
    }

    @Test
    void coverFormatComesFromTheBytes() {
        assertThat(CoverFormat.sniff(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0}))
                .contains(CoverFormat.JPEG);
        assertThat(CoverFormat.sniff(new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A}))
                .contains(CoverFormat.PNG);
        assertThat(CoverFormat.sniff(new byte[] {'R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'P'}))
                .contains(CoverFormat.WEBP);
        assertThat(CoverFormat.sniff(new byte[] {'G', 'I', 'F', '8', '9', 'a'})).isEmpty();
        assertThat(CoverFormat.sniff(new byte[] {(byte) 0xFF})).isEmpty();
    }

    @Test
    void coverIsAtMostTwoMegabytes() {
        assertThat(new Cover(CoverFormat.PNG, 2 * MIB, TOKEN).sizeBytes()).isEqualTo(2 * MIB);
        assertCode(() -> new Cover(CoverFormat.PNG, 2 * MIB + 1, TOKEN), "UPL-007");
        assertCode(() -> new Cover(CoverFormat.PNG, 0, TOKEN), "UPL-007");
    }

    @Test
    void quotaCountsUpToTwoHundredMegabytes() {
        StorageQuota.requireRoom(198 * MIB, 2 * MIB);
        assertCode(() -> StorageQuota.requireRoom(199 * MIB, 2 * MIB), "UPL-003");
        StorageQuota.requireRoom(250 * MIB, 0); // shrinking or equal edits are never refused
    }

    @Test
    void uploadKnowsItsObjectKeysAndStoredBytes() {
        TrackId id = new TrackId("0190a000-0000-7000-8000-000000000001");
        MemberId owner = new MemberId("0190a000-0000-7000-8000-0000000000aa");
        UploadTrack upload = UploadTrack.create(
                id,
                owner,
                TrackTitle.of("song"),
                new AudioFacts(1_000, null, null),
                5 * MIB,
                null,
                Instant.parse("2026-11-05T00:00:00.123456789Z"));

        assertThat(upload.createdAt()).isEqualTo(Instant.parse("2026-11-05T00:00:00.123456Z"));
        assertThat(upload.objectKeys()).containsExactly("uploads/" + owner + "/" + id + ".mp3");
        assertThat(upload.storedBytes()).isEqualTo(5 * MIB);

        UploadTrack covered = upload.replaceCover(new Cover(CoverFormat.WEBP, 100, TOKEN));
        assertThat(covered.objectKeys())
                .containsExactly("uploads/" + owner + "/" + id + ".mp3", "covers/" + id + "-" + TOKEN + ".webp");
        assertThat(covered.storedBytes()).isEqualTo(5 * MIB + 100);
    }

    private static void assertCode(Executable call, String code) {
        assertThatThrownBy(call::execute)
                .isInstanceOf(AbstractException.class)
                .extracting(e -> ((AbstractException) e).errorCode().getCode())
                .isEqualTo(code);
    }
}
