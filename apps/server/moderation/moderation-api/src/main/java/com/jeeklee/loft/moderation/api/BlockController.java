package com.jeeklee.loft.moderation.api;

import com.jeeklee.loft.moderation.api.response.BlockedUserResponse;
import com.jeeklee.loft.moderation.application.service.BlockService;
import java.security.Principal;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

/** {@code /api/me/blocks}: list, add, remove. */
@RestController
@ConditionalOnProperty(name = ModerationFeature.PROPERTY, havingValue = "true")
public class BlockController implements BlockApi {

    private final BlockService blocks;

    public BlockController(BlockService blocks) {
        this.blocks = blocks;
    }

    @Override
    public List<BlockedUserResponse> listBlocks(Principal principal) {
        return blocks.blockedBy(MemberIds.viewer(principal)).stream()
                .map(BlockedUserResponse::of)
                .toList();
    }

    @Override
    public ResponseEntity<Void> blockUser(Principal principal, String userId) {
        blocks.block(MemberIds.viewer(principal), MemberIds.parse(userId));
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> unblockUser(Principal principal, String userId) {
        blocks.unblock(MemberIds.viewer(principal), MemberIds.parse(userId));
        return ResponseEntity.noContent().build();
    }
}
