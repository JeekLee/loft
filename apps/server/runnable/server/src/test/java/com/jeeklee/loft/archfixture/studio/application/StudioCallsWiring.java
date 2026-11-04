package com.jeeklee.loft.archfixture.studio.application;

import com.jeeklee.loft.archfixture.api.FixtureWiring;

/** Violation (two rules): a BC depends on the composition root, and application depends on api. */
public final class StudioCallsWiring {
    public String wiring() {
        return FixtureWiring.name();
    }
}
