package com.jeeklee.loft.upload.domain.model;

import com.jeeklee.loft.upload.domain.model.common.MemberId;
import com.jeeklee.loft.upload.domain.model.upload.AudioFacts;
import com.jeeklee.loft.upload.domain.model.upload.Cover;
import com.jeeklee.loft.upload.domain.model.upload.CoverFormat;
import com.jeeklee.loft.upload.domain.model.upload.StorageQuota;
import com.jeeklee.loft.upload.domain.model.upload.Upload;
import com.jeeklee.loft.upload.domain.model.upload.UploadId;
import com.jeeklee.loft.upload.domain.model.upload.UploadTitle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.shared.exception.AbstractException;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class UploadValuesTest {

    private static final long MIB = 1024L * 1024L;
    private static final String TOKEN = "0123456789abcdef";

    @Test
    void titleIsOneToHundredCodePointsAfterTrimming() {
        assertCode(() -> UploadTitle.of(""), "UPL-006");
        assertCode(() -> UploadTitle.of("   "), "UPL-006");
        assertThat(UploadTitle.of(" a ").value()).isEqualTo("a");
        assertThat(UploadTitle.of("가".repeat(100)).value()).hasSize(100);
        assertCode(() -> UploadTitle.of("가".repeat(101)), "UPL-006");
        // 100 code points outside the BMP (200 UTF-16 units) are still 100 characters.
        String emoji = "🎵";
        assertThat(UploadTitle.of(emoji.repeat(100)).value()).isEqualTo(emoji.repeat(100));
        assertCode(() -> UploadTitle.of(emoji.repeat(101)), "UPL-006");
    }

    @Test
    void derivedTitlesAreCutInsteadOfRefused() {
        assertThat(UploadTitle.derived("x".repeat(150)).value()).isEqualTo("x".repeat(100));
        assertThat(UploadTitle.derived("  ").value()).isEqualTo("Untitled");
        String emoji = "🎵";
        assertThat(UploadTitle.derived(emoji.repeat(101)).value()).isEqualTo(emoji.repeat(100));
    }

    @Test
    void aCoverTokenIsSixteenHexDigits() {
        assertThatThrownBy(() -> new Cover(CoverFormat.PNG, 10, "short")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Cover(CoverFormat.PNG, 10, "0123456789ABCDEF"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void objectKeysNameTheirUpload() {
        UploadId id = new UploadId("0190a000-0000-7000-8000-000000000001");
        MemberId owner = new MemberId("0190a000-0000-7000-8000-0000000000aa");

        assertThat(Upload.uploadOf("uploads/" + owner + "/" + id + ".mp3")).contains(id);
        assertThat(Upload.uploadOf("covers/" + id + "-" + TOKEN + ".png")).contains(id);
        assertThat(Upload.uploadOf("covers/" + id + ".png")).isEmpty();
        assertThat(Upload.uploadOf("elsewhere/" + id + ".mp3")).isEmpty();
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
        UploadId id = new UploadId("0190a000-0000-7000-8000-000000000001");
        MemberId owner = new MemberId("0190a000-0000-7000-8000-0000000000aa");
        Upload upload = Upload.create(
                id,
                owner,
                UploadTitle.of("song"),
                new AudioFacts(1_000, null, null),
                5 * MIB,
                null,
                Instant.parse("2026-11-05T00:00:00.123456789Z"));

        assertThat(upload.createdAt()).isEqualTo(Instant.parse("2026-11-05T00:00:00.123456Z"));
        assertThat(upload.objectKeys()).containsExactly("uploads/" + owner + "/" + id + ".mp3");
        assertThat(upload.storedBytes()).isEqualTo(5 * MIB);

        Upload covered = upload.replaceCover(new Cover(CoverFormat.WEBP, 100, TOKEN));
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
