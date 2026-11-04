package com.jeeklee.loft.playback.api;

import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.playback.domain.model.ChannelId;
import com.jeeklee.loft.playback.domain.model.ItemId;
import com.jeeklee.loft.playback.domain.model.UploadId;
import com.jeeklee.loft.shared.exception.ExceptionCreator;

/**
 * Path and body ids. A malformed id names nothing that exists, like an unknown one: a studio id no channel
 * ({@code PLY-010}), an item id no item ({@code PLY-007}), an upload id no upload ({@code PLY-013}).
 */
final class PlaybackIds {

    private PlaybackIds() {}

    static ChannelId studio(String studioId) {
        return ChannelId.studio(studioId);
    }

    static ItemId item(String raw) {
        try {
            return new ItemId(raw);
        } catch (IllegalArgumentException e) {
            throw ExceptionCreator.create(PlaybackErrorCode.ITEM_NOT_FOUND);
        }
    }

    static UploadId upload(String raw) {
        try {
            return new UploadId(raw);
        } catch (IllegalArgumentException e) {
            throw ExceptionCreator.create(PlaybackErrorCode.UPLOAD_NOT_FOUND);
        }
    }
}
