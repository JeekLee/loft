package com.jeeklee.loft.playback.infrastructure.repository;

import com.jeeklee.loft.playback.application.repository.PlaybackChannelRepository;
import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.channel.ItemId;
import com.jeeklee.loft.playback.domain.model.channel.ItemSource;
import com.jeeklee.loft.playback.domain.model.channel.ListenerDelay;
import com.jeeklee.loft.playback.domain.model.channel.PlaybackChannel;
import com.jeeklee.loft.playback.domain.model.channel.QueueItem;
import com.jeeklee.loft.playback.domain.model.common.UploadId;
import com.jeeklee.loft.playback.infrastructure.entity.PlaybackChannelJpaEntity;
import com.jeeklee.loft.playback.infrastructure.entity.PlaybackItemJpaEntity;
import com.jeeklee.loft.playback.infrastructure.mapper.PlaybackItemEntityMapper;
import com.jeeklee.loft.playback.infrastructure.repository.jpa.JpaPlaybackChannelRepository;
import com.jeeklee.loft.playback.infrastructure.repository.jpa.JpaPlaybackItemRepository;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;

/**
 * JPA adapter for {@link PlaybackChannelRepository}. Runs inside the engine's transaction: the row lock taken by
 * {@link #lock} ({@code SELECT … FOR UPDATE}) lasts until it ends.
 */
@Repository
class PlaybackChannelRepositoryImpl implements PlaybackChannelRepository {

    private final JpaPlaybackChannelRepository channels;
    private final JpaPlaybackItemRepository items;
    private final EntityManager entityManager;

    PlaybackChannelRepositoryImpl(
            JpaPlaybackChannelRepository channels, JpaPlaybackItemRepository items, EntityManager entityManager) {
        this.channels = channels;
        this.items = items;
        this.entityManager = entityManager;
    }

    @Override
    public PlaybackChannel lock(ChannelId channel) {
        channels.createIfAbsent(channel.value());
        PlaybackChannelJpaEntity row =
                entityManager.find(PlaybackChannelJpaEntity.class, channel.value(), LockModeType.PESSIMISTIC_WRITE);
        if (row == null) {
            // A delete of this channel committed while this lock waited for it (two engines on one database; one
            // engine's channel lock rules it out). The channel is gone, and this lock never recreates it: that would
            // bring back a closed studio's channel. (A later createIfAbsent of the other engine still can, TD-042.)
            throw ExceptionCreator.create(PlaybackErrorCode.CHANNEL_NOT_FOUND);
        }
        List<QueueItem> stored = items.findChannel(channel.value()).stream()
                .map(PlaybackItemEntityMapper::toDomain)
                .toList();
        return new PlaybackChannel(
                channel, new ListenerDelay(row.listenerDelayMs()), stored, row.queuePolicy(), row.playlistCursor());
    }

    @Override
    public PlaybackChannel peek(ChannelId channel) {
        PlaybackChannelJpaEntity row = entityManager.find(PlaybackChannelJpaEntity.class, channel.value());
        if (row == null) {
            return PlaybackChannel.empty(channel);
        }
        List<QueueItem> stored = items.findChannel(channel.value()).stream()
                .map(PlaybackItemEntityMapper::toDomain)
                .toList();
        return new PlaybackChannel(
                channel, new ListenerDelay(row.listenerDelayMs()), stored, row.queuePolicy(), row.playlistCursor());
    }

    @Override
    public void save(PlaybackChannel channel) {
        PlaybackChannelJpaEntity row =
                entityManager.find(PlaybackChannelJpaEntity.class, channel.id().value());
        if (row == null) {
            channels.createIfAbsent(channel.id().value());
            row = Objects.requireNonNull(entityManager.find(
                    PlaybackChannelJpaEntity.class, channel.id().value()));
        }
        row.changeListenerDelayMs(channel.delay().ms());
        row.changeQueuePolicy(channel.queuePolicy());
        row.changePlaylistCursor(channel.playlistCursor());
        Map<UUID, PlaybackItemJpaEntity> existing = new HashMap<>();
        for (PlaybackItemJpaEntity item : items.findChannel(channel.id().value())) {
            existing.put(item.id(), item);
        }
        for (QueueItem item : channel.items()) {
            PlaybackItemJpaEntity stored = existing.remove(item.id().uuid());
            if (stored == null) {
                entityManager.persist(PlaybackItemEntityMapper.toEntity(item));
            } else if (stored.position() != item.position()) {
                stored.moveTo(item.position());
            }
        }
        existing.values().forEach(entityManager::remove);
        // (channel_id, position) is checked at commit (deferred): a reorder may pass through duplicates.
        entityManager.flush();
    }

    @Override
    public void delete(ChannelId channel) {
        // One lock order for every writer (KI-055): the channel row before its items, as lock() and save() take them.
        // Deleting the items first deadlocked against a change of the same channel that already held the row.
        entityManager.find(PlaybackChannelJpaEntity.class, channel.value(), LockModeType.PESSIMISTIC_WRITE);
        items.deleteChannel(channel.value());
        channels.deleteChannel(channel.value());
    }

    @Override
    public List<String> studioChannelsAfter(String after, int limit) {
        return entityManager
                .createQuery(
                        "select c.channelId from PlaybackChannelJpaEntity c where c.channelId like 'studio:%'"
                                + " and c.channelId > :after order by c.channelId",
                        String.class)
                .setParameter("after", after)
                .setMaxResults(limit)
                .getResultList();
    }

    @Override
    public List<ChannelId> channelsWithUpload(UploadId uploadId) {
        return items.findChannelsWith(ItemSource.UPLOAD, uploadId.value()).stream()
                .map(ChannelId::new)
                .toList();
    }

    @Override
    public List<UploadId> referencedUploads() {
        return items.findSourceRefs(ItemSource.UPLOAD).stream()
                .map(UploadId::new)
                .toList();
    }

    @Override
    public Optional<QueueItem> findItem(ItemId item) {
        return items.findById(item.uuid()).map(PlaybackItemEntityMapper::toDomain);
    }
}
