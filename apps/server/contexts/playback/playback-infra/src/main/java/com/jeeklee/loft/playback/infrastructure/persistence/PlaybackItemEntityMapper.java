package com.jeeklee.loft.playback.infrastructure.persistence;

import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.channel.ItemId;
import com.jeeklee.loft.playback.domain.model.common.MemberId;
import com.jeeklee.loft.playback.domain.model.channel.QueueItem;
import com.jeeklee.loft.playback.domain.model.channel.SongDuration;

/** {@link QueueItem} ⇄ {@link PlaybackItemJpaEntity}, by hand. */
final class PlaybackItemEntityMapper {

    private PlaybackItemEntityMapper() {}

    static PlaybackItemJpaEntity toEntity(QueueItem item) {
        return new PlaybackItemJpaEntity(
                item.id().uuid(),
                item.channelId().value(),
                item.position(),
                item.source(),
                item.sourceRef(),
                item.title(),
                item.duration().ms(),
                item.thumbnailUrl(),
                item.addedBy().uuid(),
                item.addedByName(),
                item.perform(),
                item.createdAt(),
                item.sourceUrl(),
                item.lane());
    }

    static QueueItem toDomain(PlaybackItemJpaEntity row) {
        return new QueueItem(
                ItemId.of(row.id()),
                new ChannelId(row.channelId()),
                row.position(),
                row.source(),
                row.sourceRef(),
                row.title(),
                new SongDuration(row.durationMs()),
                row.thumbnailUrl(),
                MemberId.of(row.addedByUserId()),
                row.addedByName(),
                row.perform(),
                row.createdAt(),
                row.sourceUrl(),
                row.lane());
    }
}
