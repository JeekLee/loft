package dev.jeeklee.loft.archfixture.shared;

import dev.jeeklee.loft.archfixture.api.FixtureWiring;

/** Violation: {@code shared} must not depend on the composition root. */
public final class SharedUsesWiring {
    private SharedUsesWiring() {}

    public static String wiring() {
        return FixtureWiring.name();
    }
}
