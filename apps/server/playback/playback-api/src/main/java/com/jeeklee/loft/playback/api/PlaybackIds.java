package com.jeeklee.loft.playback.api;

import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.playback.domain.model.ChannelId;
import com.jeeklee.loft.playback.domain.model.ItemId;
import com.jeeklee.loft.playback.domain.model.UploadId;
import com.jeeklee.loft.shared.exception.ExceptionCreator;

/**
 * Path and body ids. A malformed studio id names no channel ({@code PLY-010}); a malformed item or upload id names
 * nothing that exists ({@code PLY-007}), like an unknown one.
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
            throw ExceptionCreator.create(PlaybackErrorCode.ITEM_NOT_FOUND);
        }
    }
}
