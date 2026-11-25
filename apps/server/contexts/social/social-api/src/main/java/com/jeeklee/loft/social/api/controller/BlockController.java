package com.jeeklee.loft.social.api.controller;

import com.jeeklee.loft.social.api.api.BlockApi;
import com.jeeklee.loft.social.api.response.BlockedUserResponse;
import com.jeeklee.loft.social.application.service.BlockService;
import java.security.Principal;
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
    public List<BlockedUserResponse> listBlocks(Principal principal) {
        return blockService.blockedBy(BlockUserIds.viewer(principal)).stream()
                .map(BlockedUserResponse::of)
                .toList();
    }

    @Override
    public ResponseEntity<Void> blockUser(Principal principal, String userId) {
        blockService.block(BlockUserIds.viewer(principal), BlockUserIds.parse(userId));
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> unblockUser(Principal principal, String userId) {
        blockService.unblock(BlockUserIds.viewer(principal), BlockUserIds.parse(userId));
        return ResponseEntity.noContent().build();
    }
}
