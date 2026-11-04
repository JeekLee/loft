package com.jeeklee.loft.archfixture.api;

/** Stands in for the composition root ({@code com.jeeklee.loft.api}); nothing may depend on it. */
public final class FixtureWiring {
    private FixtureWiring() {}

    public static String name() {
        return "wiring";
    }
}
