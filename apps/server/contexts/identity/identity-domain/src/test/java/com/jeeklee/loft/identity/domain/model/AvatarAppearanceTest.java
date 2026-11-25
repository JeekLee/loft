package com.jeeklee.loft.identity.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.identity.domain.model.user.AvatarAppearance;
import com.jeeklee.loft.identity.domain.model.user.AvatarAxis;
import org.junit.jupiter.api.Test;

class AvatarAppearanceTest {

    private static final AvatarAppearance LOOK = new AvatarAppearance("tone-1", "bob", "plum", "tee", "none");

    @Test
    void axesUseTheManifestAxisIds() {
        assertThat(AvatarAxis.SKIN.id()).isEqualTo("skin");
        assertThat(AvatarAxis.HAIR_STYLE.id()).isEqualTo("hairStyle");
        assertThat(AvatarAxis.HAIR_COLOR.id()).isEqualTo("hairColor");
        assertThat(AvatarAxis.OUTFIT.id()).isEqualTo("outfit");
        assertThat(AvatarAxis.ACCESSORY.id()).isEqualTo("accessory");
    }

    @Test
    void optionReadsEachAxis() {
        assertThat(LOOK.option(AvatarAxis.SKIN)).isEqualTo("tone-1");
        assertThat(LOOK.option(AvatarAxis.HAIR_STYLE)).isEqualTo("bob");
        assertThat(LOOK.option(AvatarAxis.HAIR_COLOR)).isEqualTo("plum");
        assertThat(LOOK.option(AvatarAxis.OUTFIT)).isEqualTo("tee");
        assertThat(LOOK.option(AvatarAxis.ACCESSORY)).isEqualTo("none");
    }

    @Test
    void withOptionReplacesOneAxisInACopy() {
        AvatarAppearance changed = LOOK.withOption(AvatarAxis.HAIR_COLOR, "mint");

        assertThat(changed).isEqualTo(new AvatarAppearance("tone-1", "bob", "mint", "tee", "none"));
        assertThat(LOOK.hairColor()).isEqualTo("plum");
    }

    @Test
    void everyAxisIsRequired() {
        assertThatThrownBy(() -> new AvatarAppearance("tone-1", null, "plum", "tee", "none"))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("hairStyle is marked non-null but is null");
    }
}
