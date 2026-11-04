package com.jeeklee.loft.moderation.application.support;

import com.jeeklee.loft.moderation.application.dao.BlockDao;
import com.jeeklee.loft.moderation.application.dao.ReportCursor;
import com.jeeklee.loft.moderation.application.dao.ReportDao;
import com.jeeklee.loft.moderation.application.repository.BlockRepository;
import com.jeeklee.loft.moderation.application.repository.ReportRepository;
import com.jeeklee.loft.moderation.domain.model.Block;
import com.jeeklee.loft.moderation.domain.model.MemberId;
import com.jeeklee.loft.moderation.domain.model.Report;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** Blocks and reports in memory, behaving like the JPA adapters (same ordering). */
public final class InMemoryModeration implements BlockRepository, BlockDao, ReportRepository, ReportDao {

    private static final Comparator<Report> NEWEST_FIRST = Comparator.comparing(Report::createdAt)
            .thenComparing(r -> r.id().value()) // hex text order = PostgreSQL uuid order (UUID.compareTo is signed)
            .reversed();

    private final List<Block> blocks = new ArrayList<>();
    private final List<Report> reports = new ArrayList<>();
    private final List<MemberId> locks = new ArrayList<>();

    @Override
    public void lockBlocksOf(MemberId blocker) {
        locks.add(blocker);
    }

    public List<MemberId> locks() {
        return locks;
    }

    @Override
    public boolean exists(MemberId blocker, MemberId blocked) {
        return blocks.stream()
                .anyMatch(b -> b.blocker().equals(blocker) && b.blocked().equals(blocked));
    }

    @Override
    public int countByBlocker(MemberId blocker) {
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
    public boolean remove(MemberId blocker, MemberId blocked) {
        return blocks.removeIf(b -> b.blocker().equals(blocker) && b.blocked().equals(blocked));
    }

    @Override
    public int removeAllInvolving(MemberId member) {
        int before = blocks.size();
        blocks.removeIf(b -> b.involves(member));
        return before - blocks.size();
    }

    @Override
    public List<Block> blocksBy(MemberId blocker) {
        return blocks.stream()
                .filter(b -> b.blocker().equals(blocker))
                .sorted(Comparator.comparing(Block::createdAt).reversed())
                .toList();
    }

    @Override
    public List<Block> blocksInvolving(MemberId member) {
        return blocks.stream().filter(b -> b.involves(member)).toList();
    }

    public List<Block> blocks() {
        return List.copyOf(blocks);
    }

    @Override
    public void add(Report report) {
        reports.add(report);
    }

    public List<Report> reports() {
        return List.copyOf(reports);
    }

    @Override
    public List<Report> newestFirst(@Nullable ReportCursor after, int limit) {
        return reports.stream()
                .sorted(NEWEST_FIRST)
                .filter(r -> after == null
                        || r.createdAt().isBefore(after.createdAt())
                        || (r.createdAt().equals(after.createdAt())
                                && r.id().value().compareTo(after.id().value()) < 0))
                .limit(limit)
                .toList();
    }
}
