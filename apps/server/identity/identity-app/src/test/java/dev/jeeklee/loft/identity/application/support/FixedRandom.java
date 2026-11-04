package dev.jeeklee.loft.identity.application.support;

import dev.jeeklee.loft.identity.application.port.RandomPort;
import java.util.ArrayDeque;
import java.util.Deque;

/** Deterministic {@link RandomPort}: {@code nextInt} replays the queued values, then repeats the last one. */
public final class FixedRandom implements RandomPort {

    private final Deque<Integer> ints = new ArrayDeque<>();
    private int last;
    private final long nextLong;

    public FixedRandom(long nextLong, int... ints) {
        this.nextLong = nextLong;
        for (int i : ints) {
            this.ints.add(i);
        }
        this.last = ints.length == 0 ? 0 : ints[ints.length - 1];
    }

    public FixedRandom(int... ints) {
        this(0x0123_4567_89ab_cdefL, ints);
    }

    @Override
    public int nextInt(int bound) {
        Integer next = ints.poll();
        int value = next == null ? last : next;
        if (value < 0 || value >= bound) {
            throw new IllegalStateException("fixed value " + value + " out of bound " + bound);
        }
        return value;
    }

    @Override
    public long nextLong() {
        return nextLong;
    }
}
