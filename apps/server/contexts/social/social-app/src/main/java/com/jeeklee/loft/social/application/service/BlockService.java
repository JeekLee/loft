package com.jeeklee.loft.social.application.service;

import com.jeeklee.loft.social.application.dto.BlockedMember;
import com.jeeklee.loft.social.domain.model.common.UserId;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Converts adapter inputs before crossing the proxied transaction boundary (ADR-0038). */
@Service
@RequiredArgsConstructor
public class BlockService {
    private final BlockTransactions blockTransactions;

    public void blockForCaller(String blocker, String blocked) {
        block(BlockUserIds.viewer(blocker), BlockUserIds.parse(blocked));
    }

    public void unblockForCaller(String blocker, String blocked) {
        unblock(BlockUserIds.viewer(blocker), BlockUserIds.parse(blocked));
    }

    public List<BlockedMember> blockedByForCaller(String blocker) {
        return blockedBy(BlockUserIds.viewer(blocker));
    }

    public void block(UserId blocker, UserId blocked) {
        blockTransactions.block(blocker, blocked);
    }

    public void unblock(UserId blocker, UserId blocked) {
        blockTransactions.unblock(blocker, blocked);
    }

    public List<BlockedMember> blockedBy(UserId blocker) {
        return blockTransactions.blockedBy(blocker);
    }

    public Set<String> blockedUserIds(String blocker) {
        return blockedIdsOf(UserId.of(blocker)).stream()
                .map(Object::toString)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    public Set<UserId> blockedIdsOf(UserId blocker) {
        return blockTransactions.blockedIdsOf(blocker);
    }

    public int forget(UserId member) {
        return blockTransactions.forget(member);
    }
}
