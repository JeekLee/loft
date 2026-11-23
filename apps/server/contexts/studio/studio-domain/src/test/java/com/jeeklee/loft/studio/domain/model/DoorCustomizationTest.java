package com.jeeklee.loft.studio.domain.model;

import com.jeeklee.loft.studio.domain.model.common.StudioName;
import com.jeeklee.loft.studio.domain.model.studio.DoorIntro;
import com.jeeklee.loft.studio.domain.model.studio.DoorPlateColor;
import com.jeeklee.loft.studio.domain.model.studio.Studio;

import static com.jeeklee.loft.studio.domain.model.StudioFixtures.*;
import static org.assertj.core.api.Assertions.*;

import org.junit.jupiter.api.Test;

class DoorCustomizationTest {
    @Test
    void introNormalizesUnicodeAndLinesAndCountsCodePoints() {
        assertThat(DoorIntro.of("  가\r\n나\u2028🙂  ").value()).isEqualTo("가 나 🙂");
        assertThat(DoorIntro.of("🙂".repeat(80)).value()).hasSize(160);
        assertThatThrownBy(() -> DoorIntro.of("🙂".repeat(81))).hasMessageContaining("80");
        assertThat(DoorIntro.of(" \r\n ").value()).isEmpty();
    }

    @Test
    void platesAndPhotoVersionsSurviveRemovalAndOtherChanges() {
        assertThat(DoorPlateColor.values())
                .extracting(Enum::name)
                .containsExactly("VIOLET", "MINT", "AMBER", "PINK", "SKY", "ORANGE", "LEAF", "BONE");
        Studio first = allocated()
                .changePlateColor(DoorPlateColor.SKY)
                .changeDoorIntro(DoorIntro.of("hi"))
                .replaceDoorPhoto("door-photos/first.png");
        Studio removed = first.removeDoorPhoto();
        assertThat(removed.doorPhoto()).isNull();
        assertThat(removed.doorPhotoVersion()).isEqualTo(1);
        Studio second = removed.rename(StudioName.of("new")).replaceDoorPhoto("door-photos/second.png");
        assertThat(second.doorPhoto().version()).isEqualTo(2);
        assertThat(second.plateColor()).isEqualTo(DoorPlateColor.SKY);
        assertThat(second.doorIntro().value()).isEqualTo("hi");
        assertThatThrownBy(() -> second.returnStudio(NOW).changePlateColor(null))
                .hasMessageContaining("state");
    }
}
