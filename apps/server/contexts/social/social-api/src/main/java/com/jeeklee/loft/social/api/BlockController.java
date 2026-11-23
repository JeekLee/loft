package com.jeeklee.loft.social.api;

import com.jeeklee.loft.social.application.service.BlockService;
import java.security.Principal;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

/** {@code /api/me/blocks}: list, add, remove. */
@RestController
@ConditionalOnProperty(name = BlockFeature.PROPERTY, havingValue = "true")
public class BlockController implements BlockApi {

    private final BlockService blocks;

    public BlockController(BlockService blocks) {
        this.blocks = blocks;
    }

    @Override
    public List<BlockedUserResponse> listBlocks(Principal principal) {
        return blocks.blockedBy(BlockUserIds.viewer(principal)).stream()
                .map(BlockedUserResponse::of)
                .toList();
    }

    @Override
    public ResponseEntity<Void> blockUser(Principal principal, String userId) {
        blocks.block(BlockUserIds.viewer(principal), BlockUserIds.parse(userId));
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> unblockUser(Principal principal, String userId) {
        blocks.unblock(BlockUserIds.viewer(principal), BlockUserIds.parse(userId));
        return ResponseEntity.noContent().build();
    }
}
