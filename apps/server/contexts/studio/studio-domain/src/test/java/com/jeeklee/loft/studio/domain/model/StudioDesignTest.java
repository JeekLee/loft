package com.jeeklee.loft.studio.domain.model;

import com.jeeklee.loft.studio.domain.model.common.StudioIntro;
import com.jeeklee.loft.studio.domain.model.common.StudioName;
import com.jeeklee.loft.studio.domain.model.studio.DoorIntro;
import com.jeeklee.loft.studio.domain.model.studio.DoorPlateColor;
import com.jeeklee.loft.studio.domain.model.studio.FloorSlot;
import com.jeeklee.loft.studio.domain.model.studio.Studio;
import com.jeeklee.loft.studio.domain.model.studio.StudioDesign;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import com.jeeklee.loft.studio.domain.model.studio.StudioKind;
import com.jeeklee.loft.studio.domain.model.studio.StudioStatus;

import static com.jeeklee.loft.studio.domain.StudioAssertions.assertFailsWith;
import static com.jeeklee.loft.studio.domain.model.StudioFixtures.*;
import static org.assertj.core.api.Assertions.*;

import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import org.junit.jupiter.api.Test;

class StudioDesignTest {
    @Test
    void wireIdsAndMaps() {
        for (StudioDesign design : StudioDesign.values()) {
            assertThat(StudioDesign.fromId(design.id())).isSameAs(design);
            assertThat(design.mapId()).isEqualTo(design == StudioDesign.DEFAULT ? "studio" : "studio-" + design.id());
        }
        assertFailsWith(StudioErrorCode.INVALID_DESIGN, () -> StudioDesign.fromId("unknown"));
    }

    @Test
    void ownerChangeAndEndReset() {
        Studio changed = allocated().changeDesign(OWNER, StudioDesign.VINYL);
        assertThat(changed.design()).isEqualTo(StudioDesign.VINYL);
        assertThat(changed.returnStudio(NOW).design()).isEqualTo(StudioDesign.DEFAULT);
        assertThat(changed.revoke(NOW).design()).isEqualTo(StudioDesign.DEFAULT);
        assertThat(allocated().design()).isEqualTo(StudioDesign.DEFAULT);
        assertFailsWith(StudioErrorCode.NOT_STUDIO_OWNER, () -> changed.changeDesign(ADMIN, StudioDesign.LIVE));
        assertThatThrownBy(() -> changed.returnStudio(NOW).changeDesign(OWNER, StudioDesign.LIVE))
                .hasMessageContaining("STU-013");
        assertFailsWith(StudioErrorCode.DESIGN_PUBLIC_ONLY, () -> changed.changeDesignAsAdmin(StudioDesign.LIVE));
    }

    @Test
    void publicStudioRequiresAdminOperation() {
        Studio studio = new Studio(
                new StudioId("public-1"),
                StudioKind.PUBLIC,
                FloorSlot.of(1, 1),
                StudioName.of("공개"),
                StudioIntro.of(""),
                null,
                null,
                0,
                StudioStatus.ALLOCATED,
                NOW,
                null,
                null);
        assertThat(studio.changeDesignAsAdmin(StudioDesign.LISTENING).design()).isEqualTo(StudioDesign.LISTENING);
        assertFailsWith(StudioErrorCode.INVALID_STATE, () -> studio.changeDesign(OWNER, StudioDesign.LIVE));
    }

    @Test
    void unrelatedChangesKeepTheDesign() {
        Studio studio = allocated().changeDesign(OWNER, StudioDesign.RECORDING);
        assertThat(studio.rename(StudioName.of("새방"))
                        .lock("hash")
                        .unlock()
                        .changeDoorIntro(DoorIntro.of("소개"))
                        .changePlateColor(DoorPlateColor.SKY)
                        .replaceDoorPhoto("key")
                        .removeDoorPhoto()
                        .design())
                .isEqualTo(StudioDesign.RECORDING);
    }
}
