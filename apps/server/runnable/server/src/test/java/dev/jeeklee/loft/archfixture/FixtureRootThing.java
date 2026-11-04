package dev.jeeklee.loft.archfixture;

/** Violation: a class directly in the root package belongs to no BC or known package. */
public final class FixtureRootThing {
    private FixtureRootThing() {}

    public static int answer() {
        return 42;
    }
}
