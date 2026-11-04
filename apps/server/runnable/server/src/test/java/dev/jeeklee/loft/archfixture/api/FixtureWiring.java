package dev.jeeklee.loft.archfixture.api;

/** Stands in for the composition root ({@code dev.jeeklee.loft.api}); nothing may depend on it. */
public final class FixtureWiring {
    private FixtureWiring() {}

    public static String name() {
        return "wiring";
    }
}
