package com.jeeklee.loft.playback.infrastructure.repository.jpa;

import com.jeeklee.loft.playback.domain.model.channel.ItemSource;
import com.jeeklee.loft.playback.infrastructure.entity.PlaybackItemJpaEntity;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JpaPlaybackItemRepository extends JpaRepository<PlaybackItemJpaEntity, UUID> {

    @Query("select i from PlaybackItemJpaEntity i where i.channelId = :channel order by i.position")
    List<PlaybackItemJpaEntity> findChannel(@Param("channel") String channel);

    @Query("select distinct i.channelId from PlaybackItemJpaEntity i"
            + " where i.source = :source and i.sourceRef = :ref order by i.channelId")
    List<String> findChannelsWith(@Param("source") ItemSource source, @Param("ref") String ref);

    @Query("select distinct i.sourceRef from PlaybackItemJpaEntity i where i.source = :source")
    List<String> findSourceRefs(@Param("source") ItemSource source);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from PlaybackItemJpaEntity i where i.channelId = :channel")
    int deleteChannel(@Param("channel") String channel);
}
