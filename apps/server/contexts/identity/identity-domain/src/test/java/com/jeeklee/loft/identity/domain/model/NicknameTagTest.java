package com.jeeklee.loft.identity.domain.model;

import com.jeeklee.loft.identity.domain.model.user.Nickname;
import com.jeeklee.loft.identity.domain.model.user.NicknameName;
import com.jeeklee.loft.identity.domain.model.user.NicknameTag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Locale;
import org.junit.jupiter.api.Test;

class NicknameTagTest {

    @Test
    void padsToFourDigits() {
        assertThat(NicknameTag.of(7).value()).isEqualTo("0007");
        assertThat(NicknameTag.of(0).value()).isEqualTo("0000");
        assertThat(NicknameTag.of(9999).value()).isEqualTo("9999");
    }

    @Test
    void usesAsciiDigitsWhateverTheDefaultLocale() {
        Locale original = Locale.getDefault();
        try {
            for (String tag : new String[] {"th-TH-u-nu-thai", "ar-EG"}) {
                Locale.setDefault(Locale.forLanguageTag(tag));
                assertThat(NicknameTag.of(42).value()).as(tag).isEqualTo("0042");
            }
        } finally {
            Locale.setDefault(original);
        }
    }

    @Test
    void parsesFourDigits() {
        assertThat(NicknameTag.parse("0042")).isEqualTo(NicknameTag.of(42));
    }

    @Test
    void rejectsOutOfRange() {
        assertThatThrownBy(() -> NicknameTag.of(-1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> NicknameTag.of(10_000)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> NicknameTag.parse("42")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void nicknameDisplaysNameHashTag() {
        assertThat(new Nickname(NicknameName.of("루나"), NicknameTag.of(1234)).display())
                .isEqualTo("루나#1234");
    }
}
