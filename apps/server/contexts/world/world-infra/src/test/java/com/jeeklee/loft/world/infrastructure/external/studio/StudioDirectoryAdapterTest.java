package com.jeeklee.loft.world.infrastructure.external.studio;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.studio.application.dto.PasswordCheck;
import com.jeeklee.loft.studio.application.dto.StudioView;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.common.StudioIntro;
import com.jeeklee.loft.studio.domain.model.common.StudioName;
import com.jeeklee.loft.studio.domain.model.studio.FloorSlot;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import com.jeeklee.loft.studio.domain.model.studio.StudioKind;
import com.jeeklee.loft.world.application.dto.EntryGrant;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.studio.StudioEntry;
import com.jeeklee.loft.world.domain.model.studio.StudioInfo;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** The studio BC's view of a studio and of a password check, in the world's own terms (M4 S5). */
class StudioDirectoryAdapterTest {

    private static final String OWNER = "0190a3b2-0000-7000-8000-000000000001";

    @Test
    void anAllocatedStudioBecomesAnEntryOnItsFloorWithItsOwnerAndLockVersion() {
        StudioView view = new StudioView(
                new StudioId("0190a3b2-0000-7000-8000-0000000000aa"),
                StudioKind.ALLOCATED,
                FloorSlot.of(3, 2),
                StudioName.of("루나의 방"),
                StudioIntro.of(""),
                new MemberId(OWNER),
                true,
                7,
                Instant.EPOCH);

        StudioInfo redesigned = entry(com.jeeklee.loft.studio.application.dto.StudioData.of(
                        view.withDesign(com.jeeklee.loft.studio.domain.model.studio.StudioDesign.LIVE)))
                .info();
        assertThat(redesigned.design()).isEqualTo("live");
        assertThat(redesigned)
                .isNotEqualTo(entry(com.jeeklee.loft.studio.application.dto.StudioData.of(view))
                        .info());
        StudioEntry entry = entry(com.jeeklee.loft.studio.application.dto.StudioData.of(view));

        assertThat(entry.lockVersion()).isEqualTo(7);
        assertThat(entry.info())
                .isEqualTo(new StudioInfo(
                        "0190a3b2-0000-7000-8000-0000000000aa",
                        "루나의 방",
                        new ParticipantId(OWNER),
                        true,
                        new FloorId("3"),
                        2,
                        com.jeeklee.loft.world.domain.model.studio.StudioKind.ALLOCATED));
        assertThat(entry.info().doorTarget()).isEqualTo("studio:2");
    }

    @Test
    void aPublicStudioHasNoOwnerAndSitsOnTheHall() {
        StudioView view = new StudioView(
                StudioId.publicStudio(2),
                StudioKind.PUBLIC,
                FloorSlot.of(1, 2),
                StudioName.of("공개 작업실 2"),
                StudioIntro.of(""),
                null,
                false,
                0,
                Instant.EPOCH);

        StudioInfo info = entry(com.jeeklee.loft.studio.application.dto.StudioData.of(view))
                .info();

        assertThat(info.owner()).isNull();
        assertThat(info.floor()).isEqualTo(new FloorId("1"));
        assertThat(info.doorTarget()).isEqualTo("public-studio:2");
    }

    @Test
    void passwordChecksBecomeEntryGrants() {
        assertThat(grant(new PasswordCheck.Ok(4))).isEqualTo(new EntryGrant.PasswordOk(4));
        assertThat(grant(new PasswordCheck.Wrong())).isEqualTo(EntryGrant.PASSWORD_WRONG);
        assertThat(grant(new PasswordCheck.RateLimited())).isEqualTo(EntryGrant.RATE_LIMITED);
        // No password needed, or no such studio: the actor answers (it lets the caller in, or says STU-005).
        assertThat(grant(new PasswordCheck.NotLocked())).isEqualTo(EntryGrant.NONE);
        assertThat(grant(new PasswordCheck.NotFound())).isEqualTo(EntryGrant.NONE);
    }

    private static StudioEntry entry(com.jeeklee.loft.studio.application.dto.StudioData view) {
        var queries = org.mockito.Mockito.mock(
                com.jeeklee.loft.studio.application.service.StudioQueryPresentationService.class);
        org.mockito.Mockito.when(queries.directoryData()).thenReturn(java.util.List.of(view));
        var api = new com.jeeklee.loft.studio.api.internal.WorldStudiosAdapter(
                queries,
                org.mockito.Mockito.mock(com.jeeklee.loft.studio.application.service.StudioAccessService.class));
        return StudioDirectoryAdapter.entry(api.directory().getFirst());
    }

    private static EntryGrant grant(PasswordCheck check) {
        var access = org.mockito.Mockito.mock(com.jeeklee.loft.studio.application.service.StudioAccessService.class);
        org.mockito.Mockito.when(access.admitMember("studio", "user", "password"))
                .thenReturn(check);
        var api = new com.jeeklee.loft.studio.api.internal.WorldStudiosAdapter(
                org.mockito.Mockito.mock(
                        com.jeeklee.loft.studio.application.service.StudioQueryPresentationService.class),
                access);
        return StudioDirectoryAdapter.grant(api.admit("studio", "user", "password"));
    }
}
