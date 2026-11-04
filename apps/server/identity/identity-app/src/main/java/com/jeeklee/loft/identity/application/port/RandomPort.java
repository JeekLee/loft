package com.jeeklee.loft.identity.application.port;

/** Source of randomness (tags, id bits), injected so tests are deterministic. */
public interface RandomPort {

    /** A uniformly random int in {@code [0, bound)}. */
    int nextInt(int bound);

    /** A uniformly random long. */
    long nextLong();
}
