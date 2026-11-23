package com.jeeklee.loft.playback.domain.model;

import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.channel.ItemId;
import com.jeeklee.loft.playback.domain.model.channel.ItemSource;
import com.jeeklee.loft.playback.domain.model.channel.QueueItem;
import com.jeeklee.loft.playback.domain.model.channel.SongDuration;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import com.jeeklee.loft.playback.domain.model.common.UploadId;

import java.time.Instant;
import java.util.UUID;

/** Test items: SoundCloud or upload, any adder, a fixed creation time. */
public final class Items {

    public static final MemberId ALICE = new MemberId("00000000-0000-7000-8000-00000000000a");
    public static final MemberId BOB = new MemberId("00000000-0000-7000-8000-00000000000b");
    public static final MemberId CAROL = new MemberId("00000000-0000-7000-8000-00000000000c");
    private static final Instant CREATED = Instant.parse("2026-11-05T10:00:00Z");

    private Items() {}

    public static QueueItem song(ChannelId channel, long position, int durationMs) {
        return song(channel, position, durationMs, ALICE);
    }

    public static QueueItem song(ChannelId channel, long position, int durationMs, MemberId adder) {
        return new QueueItem(
                ItemId.of(UUID.randomUUID()),
                channel,
                position,
                ItemSource.SOUNDCLOUD,
                "dQw4w9WgXcQ",
                "song " + position,
                new SongDuration(durationMs),
                null,
                adder,
                "name-" + adder.value().substring(34),
                false,
                CREATED);
    }

    public static QueueItem upload(ChannelId channel, long position, UploadId upload) {
        return new QueueItem(
                ItemId.of(UUID.randomUUID()),
                channel,
                position,
                ItemSource.UPLOAD,
                upload.value(),
                "upload " + position,
                new SongDuration(60_000),
                null,
                ALICE,
                "alice",
                false,
                CREATED);
    }
}
