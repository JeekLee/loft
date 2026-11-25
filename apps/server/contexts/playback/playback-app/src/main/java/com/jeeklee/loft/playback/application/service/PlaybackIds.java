package com.jeeklee.loft.playback.application.service;

import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.channel.ItemId;
import com.jeeklee.loft.playback.domain.model.common.UploadId;
import com.jeeklee.loft.shared.exception.ExceptionCreator;

/**
 * Path and body ids. A malformed id names nothing that exists, like an unknown one: a studio id no channel
 * ({@code PLY-010}), an item id no item ({@code PLY-007}), an upload id no upload ({@code PLY-013}).
 *
 * <p>Parsing here runs before the use case's permission checks: the accepted HTTP-layer exception to "permission
 * before validation" (ruling R26, review P5 M2). A malformed id or a body without the field its source needs is
 * answered first (PLY-007/PLY-013/COM-400), even to an outsider; it reveals nothing, since such a request names
 * nothing that exists. Well-formed ids reach the use case, which keeps the ruling's order.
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
