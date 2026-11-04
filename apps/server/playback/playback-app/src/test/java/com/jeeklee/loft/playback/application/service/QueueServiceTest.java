package com.jeeklee.loft.playback.application.service;

import static com.jeeklee.loft.playback.application.service.PlaybackAssertions.assertFails;
import static com.jeeklee.loft.playback.application.service.PlaybackFixture.ADMIN;
import static com.jeeklee.loft.playback.application.service.PlaybackFixture.ALICE;
import static com.jeeklee.loft.playback.application.service.PlaybackFixture.ALLOCATED;
import static com.jeeklee.loft.playback.application.service.PlaybackFixture.ALLOCATED_ID;
import static com.jeeklee.loft.playback.application.service.PlaybackFixture.BOB;
import static com.jeeklee.loft.playback.application.service.PlaybackFixture.OWNER;
import static com.jeeklee.loft.playback.application.service.PlaybackFixture.PUBLIC_1;
import static com.jeeklee.loft.playback.application.service.PlaybackFixture.PUBLIC_2;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.playback.application.port.YouTubeMetadata.VideoInfo;
import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.playback.domain.model.ChannelId;
import com.jeeklee.loft.playback.domain.model.ItemSource;
import com.jeeklee.loft.playback.domain.model.LyricsKind;
import com.jeeklee.loft.playback.domain.model.UploadId;
import com.jeeklee.loft.playback.domain.model.VideoId;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.time.Duration;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class QueueServiceTest {

    private PlaybackFixture f;

    @BeforeEach
    void setUp() {
        f = new PlaybackFixture();
        enter(ALICE, PUBLIC_1);
        enter(BOB, PUBLIC_1);
    }

    @Nested
    class AddYouTube {

        @Test
        void storesTheVideoWithTheAddersNameSnapshotAndAnYtimgThumbnail() {
            f.youtube.put(new VideoId("dQw4w9WgXcQ"), new VideoInfo("  Never Gonna  ", OptionalLong.of(213_000)));

            ItemView item = f.queue.addYouTube(
                    ALICE, PUBLIC_1, "https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=1", OptionalInt.of(5_000));

            assertThat(item.source()).isEqualTo(ItemSource.YOUTUBE);
            assertThat(item.sourceRef()).isEqualTo("dQw4w9WgXcQ");
            assertThat(item.title()).isEqualTo("Never Gonna");
            // The Data API's duration wins over the browser's.
            assertThat(item.durationMs()).isEqualTo(213_000);
            assertThat(item.thumbnailUrl()).isEqualTo("https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg");
            assertThat(item.addedBy()).isEqualTo(ALICE.id());
            assertThat(item.addedByName()).isEqualTo("앨리스#0001");
            assertThat(item.lyrics()).isEqualTo(LyricsKind.NONE);
            assertThat(item.perform()).isFalse();
        }

        @Test
        void withoutAnApiDurationTheAddersMeasuredDurationIsUsedAndChecked() {
            f.youtube.put(new VideoId("dQw4w9WgXcQ"), new VideoInfo("t", OptionalLong.empty()));
            String url = "https://youtu.be/dQw4w9WgXcQ";

            assertFails(
                    PlaybackErrorCode.DURATION_OUT_OF_RANGE,
                    () -> f.queue.addYouTube(ALICE, PUBLIC_1, url, OptionalInt.empty()));
            assertFails(
                    PlaybackErrorCode.DURATION_OUT_OF_RANGE,
                    () -> f.queue.addYouTube(ALICE, PUBLIC_1, url, OptionalInt.of(999)));
            assertFails(
                    PlaybackErrorCode.DURATION_OUT_OF_RANGE,
                    () -> f.queue.addYouTube(ALICE, PUBLIC_1, url, OptionalInt.of(20 * 60_000 + 1)));
            assertThat(f.queue
                            .addYouTube(ALICE, PUBLIC_1, url, OptionalInt.of(200_000))
                            .durationMs())
                    .isEqualTo(200_000);
        }

        @Test
        void anApiDurationOutOfRangeIsPly003() {
            f.youtube.put(new VideoId("dQw4w9WgXcQ"), new VideoInfo("live", OptionalLong.of(0)));

            assertFails(
                    PlaybackErrorCode.DURATION_OUT_OF_RANGE,
                    () -> f.queue.addYouTube(ALICE, PUBLIC_1, "https://youtu.be/dQw4w9WgXcQ", OptionalInt.empty()));
        }

        @Test
        void someoneOutsideWithABadLinkIsPly005First() {
            assertFails(
                    PlaybackErrorCode.NOT_INSIDE,
                    () -> f.queue.addYouTube(ALICE, PUBLIC_2, "not a link", OptionalInt.empty()));
        }

        @Test
        void aBadLinkIsPly001WithoutAskingYouTube() {
            assertFails(
                    PlaybackErrorCode.INVALID_YOUTUBE_URL,
                    () -> f.queue.addYouTube(ALICE, PUBLIC_1, "https://vimeo.com/123", OptionalInt.empty()));
            assertThat(f.youtube.lookups()).isEmpty();
        }

        @Test
        void unplayableAndUnreachableComeFromTheMetadataPort() {
            assertFails(
                    PlaybackErrorCode.VIDEO_NOT_PLAYABLE,
                    () -> f.queue.addYouTube(ALICE, PUBLIC_1, "https://youtu.be/xxxxxxxxxxx", OptionalInt.empty()));
            f.youtube.failWith(ExceptionCreator.create(PlaybackErrorCode.YOUTUBE_UNAVAILABLE));
            assertFails(
                    PlaybackErrorCode.YOUTUBE_UNAVAILABLE,
                    () -> f.queue.addYouTube(ALICE, PUBLIC_1, "https://youtu.be/xxxxxxxxxxx", OptionalInt.empty()));
        }

        @Test
        void someoneOutsideIsPly005WithoutAskingYouTube() {
            assertFails(PlaybackErrorCode.NOT_INSIDE, () -> f.add(ALICE, PUBLIC_2, 10_000));
            assertFails(PlaybackErrorCode.NOT_INSIDE, () -> f.add(ADMIN, PUBLIC_1, 10_000));
            assertThat(f.youtube.lookups()).isEmpty();
        }

        @Test
        void anUnknownStudioOrTheHallIsPly010() {
            assertFails(PlaybackErrorCode.CHANNEL_NOT_FOUND, () -> f.add(ALICE, ChannelId.studio("nope"), 10_000));
            assertFails(PlaybackErrorCode.CHANNEL_NOT_FOUND, () -> f.add(ALICE, ChannelId.HALL, 10_000));
        }

        @Test
        void fiveWaitingItemsPerAdderAndThePlayingOneIsNotCounted() {
            for (int i = 0; i < 6; i++) {
                f.add(ALICE, PUBLIC_1, 60_000); // the first plays, five wait
            }

            assertFails(PlaybackErrorCode.QUEUE_FULL, () -> f.add(ALICE, PUBLIC_1, 60_000));
            assertThat(f.add(BOB, PUBLIC_1, 60_000)).isNotNull();
        }
    }

    @Nested
    class AddUpload {

        @Test
        void addsMyUploadWithItsLyricsAndCover() {
            UploadId upload = f.upload(ALICE, 180_000, LyricsKind.LRC);

            ItemView item = f.queue.addUpload(ALICE, PUBLIC_1, upload, true);

            assertThat(item.source()).isEqualTo(ItemSource.UPLOAD);
            assertThat(item.sourceRef()).isEqualTo(upload.value());
            assertThat(item.durationMs()).isEqualTo(180_000);
            assertThat(item.thumbnailUrl()).isNull();
            assertThat(item.lyrics()).isEqualTo(LyricsKind.LRC);
            assertThat(item.hasCover()).isTrue();
            assertThat(item.perform()).isTrue();
        }

        @Test
        void someoneElsesOrAnUnknownUploadIsPly013() {
            UploadId bobs = f.upload(BOB, 180_000, LyricsKind.NONE);

            assertFails(PlaybackErrorCode.UPLOAD_NOT_FOUND, () -> f.queue.addUpload(ALICE, PUBLIC_1, bobs, false));
            assertFails(
                    PlaybackErrorCode.UPLOAD_NOT_FOUND,
                    () -> f.queue.addUpload(ALICE, PUBLIC_1, UploadId.of(UUID.randomUUID()), false));
        }

        @Test
        void performNeedsLrcLyrics() {
            UploadId text = f.upload(ALICE, 180_000, LyricsKind.TEXT);
            UploadId none = f.upload(ALICE, 180_000, LyricsKind.NONE);

            assertFails(PlaybackErrorCode.PERFORM_NEEDS_LRC, () -> f.queue.addUpload(ALICE, PUBLIC_1, text, true));
            assertFails(PlaybackErrorCode.PERFORM_NEEDS_LRC, () -> f.queue.addUpload(ALICE, PUBLIC_1, none, true));
            assertThat(f.queue.addUpload(ALICE, PUBLIC_1, text, false).perform())
                    .isFalse();
        }

        @Test
        void anUploadTooLongOrTooShortIsPly003() {
            UploadId tooLong = f.upload(ALICE, 20 * 60_000 + 1, LyricsKind.NONE);

            assertFails(
                    PlaybackErrorCode.DURATION_OUT_OF_RANGE, () -> f.queue.addUpload(ALICE, PUBLIC_1, tooLong, false));
        }

        @Test
        void outsideIsPly005() {
            UploadId upload = f.upload(ALICE, 180_000, LyricsKind.NONE);

            assertFails(PlaybackErrorCode.NOT_INSIDE, () -> f.queue.addUpload(ALICE, PUBLIC_2, upload, false));
        }
    }

    @Nested
    class Changes {

        @Test
        void inAPublicStudioOnlyTheAdderAndAdminsMaySkipOrRemove() {
            ItemView alices = f.add(ALICE, PUBLIC_1, 60_000);
            ItemView alicesNext = f.add(ALICE, PUBLIC_1, 60_000);

            assertFails(PlaybackErrorCode.NOT_ALLOWED, () -> f.queue.skip(BOB, PUBLIC_1, alices.id()));
            assertFails(PlaybackErrorCode.NOT_ALLOWED, () -> f.queue.remove(BOB, PUBLIC_1, alicesNext.id()));
            assertFails(PlaybackErrorCode.NOT_ALLOWED, () -> f.queue.move(BOB, PUBLIC_1, alicesNext.id(), 0));

            f.queue.skip(ADMIN, PUBLIC_1, alices.id()); // from outside, the admin screen
            assertThat(f.playing(PUBLIC_1)).isEqualTo(alicesNext.id());
        }

        @Test
        void anAdderMayRemoveTheirOwnItemFromOutside() {
            f.add(BOB, PUBLIC_1, 60_000);
            ItemView alices = f.add(ALICE, PUBLIC_1, 60_000);
            leave(ALICE, PUBLIC_1);

            f.queue.remove(ALICE, PUBLIC_1, alices.id());

            assertThat(f.state(PUBLIC_1).upcoming()).isEmpty();
        }

        @Test
        void inAnAllocatedStudioAnyoneInsideMayChangeAnything() {
            enter(ALICE, ALLOCATED);
            enter(BOB, ALLOCATED);
            ItemView alices = f.add(ALICE, ALLOCATED, 60_000);
            ItemView a2 = f.add(ALICE, ALLOCATED, 60_000);
            ItemView a3 = f.add(ALICE, ALLOCATED, 60_000);

            f.queue.move(BOB, ALLOCATED, a3.id(), 0);
            assertThat(f.state(ALLOCATED).upcoming()).extracting(ItemView::id).containsExactly(a3.id(), a2.id());
            f.queue.skip(BOB, ALLOCATED, alices.id());
            assertThat(f.playing(ALLOCATED)).isEqualTo(a3.id());
            f.queue.remove(BOB, ALLOCATED, a2.id());
            assertThat(f.state(ALLOCATED).upcoming()).isEmpty();

            // Outside, nobody may (not even an admin), except removing your own item.
            ItemView a4 = f.add(ALICE, ALLOCATED, 60_000);
            assertFails(PlaybackErrorCode.NOT_INSIDE, () -> f.queue.remove(ADMIN, ALLOCATED, a4.id()));
            assertFails(PlaybackErrorCode.NOT_INSIDE, () -> f.queue.remove(OWNER, ALLOCATED, a4.id()));
        }

        @Test
        void unknownItemsArePly007() {
            ItemView playing = f.add(ALICE, PUBLIC_1, 60_000);
            var unknown = com.jeeklee.loft.playback.domain.model.ItemId.of(UUID.randomUUID());

            assertFails(PlaybackErrorCode.ITEM_NOT_FOUND, () -> f.queue.remove(ALICE, PUBLIC_1, unknown));
            assertFails(PlaybackErrorCode.ITEM_NOT_FOUND, () -> f.queue.move(ALICE, PUBLIC_1, unknown, 0));
            assertFails(PlaybackErrorCode.ITEM_NOT_FOUND, () -> f.queue.skip(ALICE, PUBLIC_1, unknown));
            // The playing item does not move.
            assertFails(PlaybackErrorCode.ITEM_NOT_FOUND, () -> f.queue.move(ALICE, PUBLIC_1, playing.id(), 1));
        }

        @Test
        void aRefusedChangeChangesNothingAndPublishesNothing() {
            f.add(ALICE, PUBLIC_1, 60_000);
            ItemView waiting = f.add(ALICE, PUBLIC_1, 60_000);
            int published = f.publisher.of(PUBLIC_1).size();
            var before = f.channels.stored(PUBLIC_1);

            assertFails(PlaybackErrorCode.NOT_ALLOWED, () -> f.queue.remove(BOB, PUBLIC_1, waiting.id()));

            assertThat(f.channels.stored(PUBLIC_1)).isEqualTo(before);
            assertThat(f.publisher.of(PUBLIC_1)).hasSize(published);
        }

        @Test
        void eachChangeIsPublishedOnce() {
            int before = f.publisher.of(PUBLIC_1).size();
            f.add(ALICE, PUBLIC_1, 60_000);
            ItemView second = f.add(ALICE, PUBLIC_1, 60_000);
            f.add(ALICE, PUBLIC_1, 60_000);
            f.queue.move(ALICE, PUBLIC_1, second.id(), 1);
            f.queue.remove(ALICE, PUBLIC_1, second.id());

            assertThat(f.publisher.of(PUBLIC_1)).hasSize(before + 5);
        }
    }

    @Nested
    class Delay {

        @Test
        void theOwnerSetsAnAllocatedStudiosDelayAndAdminsThePublicOnes() {
            f.queue.setDelay(OWNER, ALLOCATED, 750);
            f.queue.setDelay(ADMIN, PUBLIC_1, 1_500);

            assertThat(f.state(ALLOCATED).listenerDelayMs()).isEqualTo(750);
            assertThat(f.state(PUBLIC_1).listenerDelayMs()).isEqualTo(1_500);
            assertFails(PlaybackErrorCode.NOT_ALLOWED, () -> f.queue.setDelay(ALICE, ALLOCATED, 750));
            assertFails(PlaybackErrorCode.NOT_ALLOWED, () -> f.queue.setDelay(ADMIN, ALLOCATED, 750));
            assertFails(PlaybackErrorCode.NOT_ALLOWED, () -> f.queue.setDelay(ALICE, PUBLIC_1, 750));
        }

        @Test
        void permissionIsCheckedBeforeTheValue() {
            assertFails(PlaybackErrorCode.NOT_ALLOWED, () -> f.queue.setDelay(ALICE, ALLOCATED, 425));
            assertFails(PlaybackErrorCode.NOT_ALLOWED, () -> f.queue.setDelay(ALICE, PUBLIC_1, 9_999));
        }

        @Test
        void outOfRangeIsPly009() {
            assertFails(PlaybackErrorCode.INVALID_DELAY, () -> f.queue.setDelay(OWNER, ALLOCATED, 425));
            assertFails(PlaybackErrorCode.INVALID_DELAY, () -> f.queue.setDelay(OWNER, ALLOCATED, 1_550));
        }
    }

    @Nested
    class StateAndClear {

        @Test
        void theStateIsForPeopleInsideAndAdmins() {
            f.add(ALICE, PUBLIC_1, 60_000);

            assertThat(f.queue.state(ALICE, PUBLIC_1).nowPlaying()).isNotNull();
            assertThat(f.queue.state(ADMIN, PUBLIC_1).nowPlaying()).isNotNull();
            assertFails(PlaybackErrorCode.NOT_INSIDE, () -> f.queue.state(ALICE, PUBLIC_2));
            assertFails(PlaybackErrorCode.CHANNEL_NOT_FOUND, () -> f.queue.state(ADMIN, ChannelId.studio("gone")));
        }

        @Test
        void theOwnerReadsAndSetsTheDelayOfTheirStudioFromOutside() {
            assertThat(f.audience.isInside(OWNER.id(), ALLOCATED)).isFalse();

            f.queue.setDelay(OWNER, ALLOCATED, 900);

            assertThat(f.queue.state(OWNER, ALLOCATED).listenerDelayMs()).isEqualTo(900);
            assertFails(PlaybackErrorCode.NOT_INSIDE, () -> f.queue.state(ALICE, ALLOCATED));
            assertFails(PlaybackErrorCode.NOT_INSIDE, () -> f.queue.state(OWNER, PUBLIC_2));
        }

        @Test
        void anAdminReadsAnAllocatedStudioOnlyFromInside() {
            assertFails(PlaybackErrorCode.NOT_INSIDE, () -> f.queue.state(ADMIN, ALLOCATED));
            enter(ADMIN, ALLOCATED);
            assertThat(f.queue.state(ADMIN, ALLOCATED).nowPlaying()).isNull();
        }

        @Test
        void clearingARevokedStudioEmptiesItsQueueAndStopsIt() {
            enter(ALICE, ALLOCATED);
            f.add(ALICE, ALLOCATED, 60_000);
            f.add(ALICE, ALLOCATED, 60_000);
            f.studios.remove(ALLOCATED_ID);

            f.queue.clear(ALLOCATED);

            PlaybackStateView cleared = f.publisher.last(ALLOCATED);
            assertThat(cleared.nowPlaying()).isNull();
            assertThat(cleared.upcoming()).isEmpty();
            assertThat(f.channels.has(ALLOCATED)).isFalse();
            assertThat(f.scheduler.pending()).isZero();
            // Its old timer would have found nothing anyway.
            f.scheduler.advance(Duration.ofMinutes(2));
            assertThat(f.publisher.last(ALLOCATED)).isEqualTo(cleared);
        }

        @Test
        void removingAnUploadDropsItEverywhereAndSkipsItWherePlaying() {
            UploadId upload = f.upload(ALICE, 60_000, LyricsKind.NONE);
            UploadId other = f.upload(ADMIN, 60_000, LyricsKind.NONE);
            f.queue.addUpload(ALICE, PUBLIC_1, upload, false); // plays in public-1
            ItemView next = f.add(ALICE, PUBLIC_1, 60_000);
            enter(ALICE, ALLOCATED);
            f.add(ALICE, ALLOCATED, 60_000);
            f.queue.addUpload(ALICE, ALLOCATED, upload, false); // waits in the allocated studio
            f.hall.add(ADMIN, other);

            f.queue.removeUpload(upload);

            assertThat(f.playing(PUBLIC_1)).isEqualTo(next.id());
            assertThat(f.state(ALLOCATED).upcoming()).isEmpty();
            assertThat(f.state(ChannelId.HALL).upcoming()).hasSize(1);
        }
    }

    private void enter(Actor actor, ChannelId channel) {
        f.audience.enter(actor.id(), channel);
        f.engine.occupancyChanged(channel, true);
    }

    private void leave(Actor actor, ChannelId channel) {
        f.audience.leave(actor.id(), channel);
        if (!f.audience.isOccupied(channel)) {
            f.engine.occupancyChanged(channel, false);
        }
    }
}
