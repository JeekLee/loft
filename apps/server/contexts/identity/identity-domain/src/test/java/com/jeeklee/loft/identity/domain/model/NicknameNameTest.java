package com.jeeklee.loft.identity.domain.model;

import com.jeeklee.loft.identity.domain.model.user.NicknameName;

import static com.jeeklee.loft.identity.domain.IdentityAssertions.assertFailsWith;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.identity.domain.exception.IdentityErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class NicknameNameTest {

    @Test
    void trimsAndCollapsesInnerSpaces() {
        assertThat(NicknameName.of("  루  나  ").value()).isEqualTo("루 나");
    }

    @Test
    void normalizesToNfc() {
        // "루" as decomposed jamo (ᄅ + ᅮ) composes to the syllable U+B8E8.
        assertThat(NicknameName.of("루나").value()).isEqualTo("루나");
    }

    @Test
    void keyIsLowercase() {
        NicknameName name = NicknameName.of("Luna Moon");
        assertThat(name.value()).isEqualTo("Luna Moon");
        assertThat(name.key()).isEqualTo("luna moon");
    }

    @Test
    void acceptsTwoAndTwelveCharacters() {
        assertThat(NicknameName.of("ab").value()).isEqualTo("ab");
        assertThat(NicknameName.of("가나다라마바사아자차카타").value()).hasSize(12);
        assertThat(NicknameName.of("luna_99 별").value()).isEqualTo("luna_99 별");
    }

    @ParameterizedTest
    @ValueSource(strings = {"a", "   a   ", "가나다라마바사아자차카타파", "루나!", "루나😀", "루\t나", "ㄹㅜ", "", "   "})
    void rejectsInvalidFormat(String raw) {
        assertFailsWith(IdentityErrorCode.INVALID_NICKNAME, () -> NicknameName.of(raw));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Admin", "loft", "System", "관리자", "관 리 자", "운영자", "시스템", "Ad min"})
    void rejectsReservedWords(String raw) {
        assertFailsWith(IdentityErrorCode.RESERVED_NICKNAME, () -> NicknameName.of(raw));
    }

    @Test
    void equalityFollowsNormalizedValue() {
        assertThat(NicknameName.of(" 루  나")).isEqualTo(NicknameName.of("루 나"));
    }
}
