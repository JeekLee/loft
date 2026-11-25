package com.jeeklee.loft.social.api.controller;

import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import com.jeeklee.loft.social.api.api.BlockApi;
import com.jeeklee.loft.social.api.response.BlockedUserResponse;
import com.jeeklee.loft.social.application.service.BlockService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

/** {@code /api/me/blocks}: list, add, remove. */
@RestController
@RequiredArgsConstructor
public class BlockController implements BlockApi {

    private final BlockService blockService;

    @Override
    public List<BlockedUserResponse> listBlocks(@CurrentUserId String callerId) {
        return blockService.blockedBy(BlockUserIds.viewer(callerId)).stream()
                .map(BlockedUserResponse::of)
                .toList();
    }

    @Override
    public ResponseEntity<Void> blockUser(@CurrentUserId String callerId, String userId) {
        blockService.block(BlockUserIds.viewer(callerId), BlockUserIds.parse(userId));
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> unblockUser(@CurrentUserId String callerId, String userId) {
        blockService.unblock(BlockUserIds.viewer(callerId), BlockUserIds.parse(userId));
        return ResponseEntity.noContent().build();
    }
}
