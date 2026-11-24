package com.jeeklee.loft.playback.application.service;

import com.jeeklee.loft.playback.application.dto.Actor;
import com.jeeklee.loft.playback.application.port.ChannelAudience;
import com.jeeklee.loft.playback.application.port.MediaUrls;
import com.jeeklee.loft.playback.application.port.MediaUrls.ItemMedia;
import com.jeeklee.loft.playback.application.repository.PlaybackChannelRepository;
import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.playback.domain.model.channel.ItemId;
import com.jeeklee.loft.playback.domain.model.channel.ItemSource;
import com.jeeklee.loft.playback.domain.model.channel.QueueItem;
import com.jeeklee.loft.playback.domain.model.common.UploadId;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import org.springframework.stereotype.Service;

/**
 * An uploaded item's read URLs (ruling R9: never broadcast, handed out one item at a time). Only the
 * item's channel audience (someone inside that studio, or in the hall for a hall item) and admins get them.
 */
@Service
public class PlaybackMediaService {

    private final PlaybackChannelRepository channels;
    private final ChannelAudience audience;
    private final MediaUrls media;

    public PlaybackMediaService(PlaybackChannelRepository channels, ChannelAudience audience, MediaUrls media) {
        this.channels = channels;
        this.audience = audience;
        this.media = media;
    }

    /**
     * {@code PLY-007} for an unknown item, a SoundCloud item or an upload that is gone; {@code PLY-005} for someone
     * outside the item's channel.
     *
     * <p>Order, on purpose (review P5 M4): the item is looked up first (unknown: 404), then the audience (403), then
     * the source and the media (404). An outsider can tell an existing item id (403) from an unknown one (404); item
     * ids are random UUID v7, so that reveals nothing guessable. Do not move the source or media checks before the
     * audience check: an outsider would then learn which items are SoundCloud songs and which uploads still exist.
     */
    public ItemMedia media(Actor actor, ItemId itemId) {
        QueueItem item = channels.findItem(itemId).orElseThrow(PlaybackMediaService::notFound);
        if (!actor.admin() && !audience.isInside(actor.id(), item.channelId())) {
            throw ExceptionCreator.create(PlaybackErrorCode.NOT_INSIDE);
        }
        if (item.source() != ItemSource.UPLOAD) {
            throw notFound();
        }
        return media.forUpload(new UploadId(item.sourceRef())).orElseThrow(PlaybackMediaService::notFound);
    }

    private static RuntimeException notFound() {
        return ExceptionCreator.create(PlaybackErrorCode.ITEM_NOT_FOUND);
    }
}
