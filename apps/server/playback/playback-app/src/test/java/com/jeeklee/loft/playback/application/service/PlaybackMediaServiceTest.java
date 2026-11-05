package com.jeeklee.loft.playback.application.service;

import static com.jeeklee.loft.playback.application.service.PlaybackAssertions.assertFails;
import static com.jeeklee.loft.playback.application.service.PlaybackFixture.ADMIN;
import static com.jeeklee.loft.playback.application.service.PlaybackFixture.ALICE;
import static com.jeeklee.loft.playback.application.service.PlaybackFixture.BOB;
import static com.jeeklee.loft.playback.application.service.PlaybackFixture.PUBLIC_1;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.playback.application.port.MediaUrls;
import com.jeeklee.loft.playback.application.port.MediaUrls.ItemMedia;
import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.playback.domain.model.ChannelId;
import com.jeeklee.loft.playback.domain.model.ItemId;
import com.jeeklee.loft.playback.domain.model.LyricsKind;
import com.jeeklee.loft.playback.domain.model.UploadId;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** {@code GET /api/playback/items/{itemId}/media}'s rules (ruling R9): the channel's audience or an admin only. */
class PlaybackMediaServiceTest {

    private static final Instant EXPIRES = Instant.parse("2026-11-05T11:00:00Z");

    private PlaybackFixture f;
    private final Map<UploadId, ItemMedia> media = new HashMap<>();
    private PlaybackMediaService service;

    @BeforeEach
    void setUp() {
        f = new PlaybackFixture();
        MediaUrls urls = uploadId -> Optional.ofNullable(media.get(uploadId));
        service = new PlaybackMediaService(f.channels, f.audience, urls);
    }

    @Test
    void someoneInsideGetsTheUploadsUrls() {
        f.audience.enter(ALICE.id(), PUBLIC_1);
        f.audience.enter(BOB.id(), PUBLIC_1);
        UploadId upload = f.upload(ALICE, 60_000, LyricsKind.LRC);
        ItemMedia expected = new ItemMedia(
                "https://media.test/a.mp3",
                "https://media.test/a.jpg",
                "[00:01]la",
                LyricsKind.LRC,
                EXPIRES,
                null,
                null);
        media.put(upload, expected);
        ItemView item = f.queue.addUpload(ALICE, PUBLIC_1, upload, false);

        assertThat(service.media(BOB, item.id())).isEqualTo(expected);
    }

    @Test
    void someoneOutsideTheChannelIsPly005AndAnAdminIsNot() {
        f.audience.enter(ALICE.id(), PUBLIC_1);
        UploadId upload = f.upload(ALICE, 60_000, LyricsKind.NONE);
        media.put(upload, new ItemMedia("https://media.test/a.mp3", null, null, LyricsKind.NONE, EXPIRES, null, null));
        ItemView item = f.queue.addUpload(ALICE, PUBLIC_1, upload, false);

        assertFails(PlaybackErrorCode.NOT_INSIDE, () -> service.media(BOB, item.id()));
        assertThat(service.media(ADMIN, item.id()).audioUrl()).isEqualTo("https://media.test/a.mp3");
    }

    @Test
    void theHallsAudienceIsTheHall() {
        UploadId upload = f.upload(ADMIN, 60_000, LyricsKind.NONE);
        media.put(upload, new ItemMedia("https://media.test/h.mp3", null, null, LyricsKind.NONE, EXPIRES, null, null));
        ItemView item = f.hall.add(ADMIN, upload);

        assertFails(PlaybackErrorCode.NOT_INSIDE, () -> service.media(ALICE, item.id()));
        f.audience.enter(ALICE.id(), ChannelId.HALL);
        assertThat(service.media(ALICE, item.id()).audioUrl()).isEqualTo("https://media.test/h.mp3");
    }

    @Test
    void aSoundCloudItemHasNoMedia() {
        f.audience.enter(ALICE.id(), PUBLIC_1);
        ItemView item = f.add(ALICE, PUBLIC_1, 60_000);

        assertFails(PlaybackErrorCode.ITEM_NOT_FOUND, () -> service.media(ALICE, item.id()));
    }

    @Test
    void anUnknownItemOrAnUploadWithoutMediaIsPly007() {
        f.audience.enter(ALICE.id(), PUBLIC_1);
        assertFails(PlaybackErrorCode.ITEM_NOT_FOUND, () -> service.media(ALICE, ItemId.of(UUID.randomUUID())));

        UploadId upload = f.upload(ALICE, 60_000, LyricsKind.NONE);
        ItemView item = f.queue.addUpload(ALICE, PUBLIC_1, upload, false);
        assertFails(PlaybackErrorCode.ITEM_NOT_FOUND, () -> service.media(ALICE, item.id()));
    }

    @Test
    void anUnknownItemIsPly007EvenForSomeoneOutside() {
        assertFails(PlaybackErrorCode.ITEM_NOT_FOUND, () -> service.media(BOB, ItemId.of(UUID.randomUUID())));
    }
}
