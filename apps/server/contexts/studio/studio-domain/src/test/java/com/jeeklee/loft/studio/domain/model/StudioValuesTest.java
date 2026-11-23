package com.jeeklee.loft.studio.domain.model;

import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.common.Reason;
import com.jeeklee.loft.studio.domain.model.common.StudioIntro;
import com.jeeklee.loft.studio.domain.model.common.StudioName;
import com.jeeklee.loft.studio.domain.model.studio.FloorNumber;
import com.jeeklee.loft.studio.domain.model.studio.SlotNumber;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import com.jeeklee.loft.studio.domain.model.studio.StudioPassword;

import static com.jeeklee.loft.studio.domain.StudioAssertions.assertFailsWith;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import org.junit.jupiter.api.Test;

class StudioValuesTest {

    @Test
    void studioNameIsOneToTwentyCodePointsAfterTrimming() {
        assertFailsWith(StudioErrorCode.INVALID_STUDIO_NAME, () -> StudioName.of(""));
        assertFailsWith(StudioErrorCode.INVALID_STUDIO_NAME, () -> StudioName.of("   "));
        assertThat(StudioName.of("a").value()).isEqualTo("a");
        assertThat(StudioName.of("  루나의 방  ").value()).isEqualTo("루나의 방");
        assertThat(StudioName.of("가".repeat(20)).value()).hasSize(20);
        assertFailsWith(StudioErrorCode.INVALID_STUDIO_NAME, () -> StudioName.of("가".repeat(21)));
    }

    @Test
    void studioNameCountsAnEmojiAsOneCodePoint() {
        String emoji = "🎸"; // two UTF-16 chars, one code point
        assertThat(StudioName.of(emoji).value()).isEqualTo(emoji);
        assertThat(StudioName.of(emoji.repeat(20)).value()).isEqualTo(emoji.repeat(20));
        assertFailsWith(StudioErrorCode.INVALID_STUDIO_NAME, () -> StudioName.of(emoji.repeat(21)));
    }

    @Test
    void studioNameRejectsLineBreaks() {
        assertFailsWith(StudioErrorCode.INVALID_STUDIO_NAME, () -> StudioName.of("a\nb"));
        assertFailsWith(StudioErrorCode.INVALID_STUDIO_NAME, () -> StudioName.of("a\rb"));
        assertFailsWith(StudioErrorCode.INVALID_STUDIO_NAME, () -> StudioName.of("a b"));
        assertFailsWith(StudioErrorCode.INVALID_STUDIO_NAME, () -> StudioName.of("a\tb"));
    }

    @Test
    void introIsZeroToTwoHundredCodePoints() {
        assertThat(StudioIntro.of("").value()).isEmpty();
        assertThat(StudioIntro.of("  hi  ").value()).isEqualTo("hi");
        assertThat(StudioIntro.of("x".repeat(200)).value()).hasSize(200);
        assertThat(StudioIntro.of("첫 줄\n둘째 줄").value()).isEqualTo("첫 줄\n둘째 줄");
        assertFailsWith(StudioErrorCode.INVALID_STUDIO_INTRO, () -> StudioIntro.of("x".repeat(201)));
    }

    @Test
    void reasonIsOneToTwoHundredCodePointsAfterTrimming() {
        assertFailsWith(StudioErrorCode.INVALID_REASON, () -> Reason.of(""));
        assertFailsWith(StudioErrorCode.INVALID_REASON, () -> Reason.of(" \n "));
        assertThat(Reason.of(" 규칙 위반 ").value()).isEqualTo("규칙 위반");
        assertThat(Reason.of("r".repeat(200)).value()).hasSize(200);
        assertFailsWith(StudioErrorCode.INVALID_REASON, () -> Reason.of("r".repeat(201)));
    }

    @Test
    void passwordIsFourToThirtyTwoCodePoints() {
        assertFailsWith(StudioErrorCode.INVALID_PASSWORD, () -> StudioPassword.of("abc"));
        assertThat(StudioPassword.of("abcd").reveal()).isEqualTo("abcd");
        assertThat(StudioPassword.of("p".repeat(32)).reveal()).hasSize(32);
        assertFailsWith(StudioErrorCode.INVALID_PASSWORD, () -> StudioPassword.of("p".repeat(33)));
        // Not trimmed: spaces are part of a password.
        assertThat(StudioPassword.of(" ab ").reveal()).isEqualTo(" ab ");
    }

    @Test
    void passwordNeverShowsInToStringOrErrors() {
        String secret = "hunter2-secret";
        assertThat(StudioPassword.of(secret).toString()).doesNotContain(secret).doesNotContain("hunter");
        assertThatThrownBy(() -> StudioPassword.of("x" + "y".repeat(40))).hasMessageNotContaining("yyyy");
    }

    @Test
    void slotAndFloorBounds() {
        assertThatThrownBy(() -> new SlotNumber(0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SlotNumber(5)).isInstanceOf(IllegalArgumentException.class);
        assertThat(new SlotNumber(4).value()).isEqualTo(4);
        assertThatThrownBy(() -> new FloorNumber(0)).isInstanceOf(IllegalArgumentException.class);
        assertThat(new FloorNumber(1).allocatable()).isFalse();
        assertThat(new FloorNumber(2).allocatable()).isTrue();
        assertThat(new FloorNumber(2).next()).isEqualTo(new FloorNumber(3));
    }

    @Test
    void idsAreNonBlankAndMemberIdIsAUuid() {
        assertThatThrownBy(() -> new StudioId(" ")).isInstanceOf(IllegalArgumentException.class);
        assertThat(StudioId.publicStudio(1).value()).isEqualTo("public-1");
        assertThatThrownBy(() -> new MemberId("nope")).isInstanceOf(IllegalArgumentException.class);
        assertThat(new MemberId("0190A1B2-C3D4-7E5F-8A9B-0C1D2E3F4A5B").value())
                .isEqualTo("0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a5b");
    }
}
