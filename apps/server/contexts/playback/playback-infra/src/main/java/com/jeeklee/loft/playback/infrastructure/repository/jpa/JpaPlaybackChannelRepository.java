package com.jeeklee.loft.playback.infrastructure.repository.jpa;

import com.jeeklee.loft.playback.infrastructure.entity.PlaybackChannelJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JpaPlaybackChannelRepository extends JpaRepository<PlaybackChannelJpaEntity, String> {

    /** Creates the channel's row with the default delay unless it exists (two first changes may race). */
    @Modifying(flushAutomatically = true)
    @Query(
            value =
                    "insert into {h-schema}playback_channel (channel_id) values (:channel) on conflict (channel_id) do nothing",
            nativeQuery = true)
    int createIfAbsent(@Param("channel") String channel);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from PlaybackChannelJpaEntity c where c.channelId = :channel")
    int deleteChannel(@Param("channel") String channel);
}
