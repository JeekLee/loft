package com.jeeklee.loft.social.application.support;

import com.jeeklee.loft.social.application.dao.BlockDao;
import com.jeeklee.loft.social.application.repository.BlockRepository;
import com.jeeklee.loft.social.domain.model.block.Block;
import com.jeeklee.loft.social.domain.model.common.UserId;
import java.util.*;

/** Blocks in memory with the production query direction and ordering. */
public class InMemoryBlocks implements BlockRepository, BlockDao {
    private final List<Block> blocks = new ArrayList<>();
    private final List<UserId> locks = new ArrayList<>();

    @Override
    public void lockBlocksOf(UserId blocker) {
        locks.add(blocker);
    }

    public List<UserId> locks() {
        return locks;
    }

    @Override
    public boolean exists(UserId blocker, UserId blocked) {
        return blocks.stream()
                .anyMatch(b -> b.blocker().equals(blocker) && b.blocked().equals(blocked));
    }

    @Override
    public int countByBlocker(UserId blocker) {
        return (int) blocks.stream().filter(b -> b.blocker().equals(blocker)).count();
    }

    @Override
    public void add(Block block) {
        if (exists(block.blocker(), block.blocked())) {
            throw new IllegalStateException("duplicate block");
        }
        blocks.add(block);
    }

    @Override
    public boolean remove(UserId blocker, UserId blocked) {
        return blocks.removeIf(b -> b.blocker().equals(blocker) && b.blocked().equals(blocked));
    }

    @Override
    public int removeAllInvolving(UserId member) {
        int before = blocks.size();
        blocks.removeIf(b -> b.involves(member));
        return before - blocks.size();
    }

    @Override
    public boolean existsEitherWay(UserId a, UserId b) {
        return exists(a, b) || exists(b, a);
    }

    @Override
    public List<Block> blocksBy(UserId blocker) {
        return blocks.stream()
                .filter(b -> b.blocker().equals(blocker))
                .sorted(Comparator.comparing(Block::createdAt).reversed())
                .toList();
    }

    public List<Block> blocks() {
        return List.copyOf(blocks);
    }
}
